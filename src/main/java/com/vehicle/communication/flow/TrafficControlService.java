package com.vehicle.communication.flow;

import com.vehicle.communication.message.Message;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 流量控制服务
 * 提供消息流量监控和限制功能，确保系统在高负载情况下的稳定性
 */
@Service
@Slf4j
public class TrafficControlService {

    // 全局流量限制配置
    private final TrafficLimitConfig globalLimit = new TrafficLimitConfig(1000, 10000, 100);
    
    // 协议级别的流量限制配置
    private final Map<String, TrafficLimitConfig> protocolLimits = new ConcurrentHashMap<>();
    
    // 服务级别的流量限制配置
    private final Map<String, TrafficLimitConfig> serviceLimits = new ConcurrentHashMap<>();
    
    // 当前流量统计
    private final TrafficStats globalStats = new TrafficStats();
    private final Map<String, TrafficStats> protocolStats = new ConcurrentHashMap<>();
    private final Map<String, TrafficStats> serviceStats = new ConcurrentHashMap<>();
    
    // 流量控制状态
    private boolean globalThrottlingEnabled = false;
    private final Map<String, Boolean> protocolThrottlingEnabled = new ConcurrentHashMap<>();

    public TrafficControlService() {
        // 初始化默认协议流量限制
        protocolLimits.put("SOME_IP", new TrafficLimitConfig(500, 5000, 50));
        protocolLimits.put("DDS", new TrafficLimitConfig(400, 4000, 40));
        protocolLimits.put("DO_IP", new TrafficLimitConfig(200, 2000, 20));
        protocolLimits.put("TSN", new TrafficLimitConfig(300, 3000, 30));
        
        log.info("Traffic control service initialized with default limits");
    }

    /**
     * 检查消息是否允许通过流量控制
     * @param message 要检查的消息
     * @return true表示允许通过，false表示被限流
     */
    public boolean allowMessage(Message message) {
        String protocolType = message.getProtocolType();
        String serviceKey = message.getServiceId() + ":" + message.getInstanceId();
        int messageSize = message.getPayload() != null ? message.getPayload().length : 0;
        
        // 更新流量统计
        updateStats(globalStats, messageSize);
        updateStats(protocolStats.computeIfAbsent(protocolType, k -> new TrafficStats()), messageSize);
        updateStats(serviceStats.computeIfAbsent(serviceKey, k -> new TrafficStats()), messageSize);
        
        // 检查全局流量限制
        if (!checkLimit(globalLimit, globalStats) || globalThrottlingEnabled) {
            log.warn("Message rejected by global traffic control");
            return false;
        }
        
        // 检查协议级流量限制
        TrafficLimitConfig protocolLimit = protocolLimits.get(protocolType);
        TrafficStats protocolStat = protocolStats.get(protocolType);
        if (protocolLimit != null && protocolStat != null && 
            (!checkLimit(protocolLimit, protocolStat) || 
             protocolThrottlingEnabled.getOrDefault(protocolType, false))) {
            log.warn("Message rejected by protocol traffic control: {}", protocolType);
            return false;
        }
        
        // 检查服务级流量限制
        TrafficLimitConfig serviceLimit = serviceLimits.get(serviceKey);
        TrafficStats serviceStat = serviceStats.get(serviceKey);
        if (serviceLimit != null && serviceStat != null && !checkLimit(serviceLimit, serviceStat)) {
            log.warn("Message rejected by service traffic control: {}", serviceKey);
            return false;
        }
        
        return true;
    }

    /**
     * 更新流量统计
     */
    private void updateStats(TrafficStats stats, int messageSize) {
        stats.getMessageCount().incrementAndGet();
        stats.getByteCount().addAndGet(messageSize);
        
        // 检查是否需要重置计数器（每秒）
        long currentTime = System.currentTimeMillis() / 1000;
        if (currentTime > stats.getLastResetTime()) {
            synchronized (stats) {
                if (currentTime > stats.getLastResetTime()) {
                    stats.setLastResetTime(currentTime);
                    stats.setMessagesPerSecond(stats.getMessageCount().getAndSet(1));
                    stats.setBytesPerSecond(stats.getByteCount().getAndSet(messageSize));
                }
            }
        }
    }

    /**
     * 检查是否超过流量限制
     */
    private boolean checkLimit(TrafficLimitConfig limit, TrafficStats stats) {
        return stats.getMessagesPerSecond() < limit.getMessagesPerSecondLimit() &&
               stats.getBytesPerSecond() < limit.getBytesPerSecondLimit();
    }

    /**
     * 设置全局流量限制
     */
    public void setGlobalLimit(int messagesPerSecond, int bytesPerSecond, int burstSize) {
        globalLimit.setMessagesPerSecondLimit(messagesPerSecond);
        globalLimit.setBytesPerSecondLimit(bytesPerSecond);
        globalLimit.setBurstSize(burstSize);
        log.info("Updated global traffic limit: {} msg/s, {} bytes/s, burst: {}", 
                 messagesPerSecond, bytesPerSecond, burstSize);
    }

    /**
     * 设置协议级流量限制
     */
    public void setProtocolLimit(String protocolType, int messagesPerSecond, int bytesPerSecond, int burstSize) {
        protocolLimits.put(protocolType, new TrafficLimitConfig(messagesPerSecond, bytesPerSecond, burstSize));
        log.info("Updated traffic limit for {}: {} msg/s, {} bytes/s, burst: {}", 
                 protocolType, messagesPerSecond, bytesPerSecond, burstSize);
    }

    /**
     * 设置服务级流量限制
     */
    public void setServiceLimit(long serviceId, int instanceId, int messagesPerSecond, int bytesPerSecond) {
        String serviceKey = serviceId + ":" + instanceId;
        serviceLimits.put(serviceKey, new TrafficLimitConfig(messagesPerSecond, bytesPerSecond, messagesPerSecond));
        log.info("Updated traffic limit for service {}/{}: {} msg/s, {} bytes/s", 
                 serviceId, instanceId, messagesPerSecond, bytesPerSecond);
    }

    /**
     * 启用全局节流
     */
    public void enableGlobalThrottling() {
        globalThrottlingEnabled = true;
        log.warn("Global traffic throttling enabled");
    }

    /**
     * 禁用全局节流
     */
    public void disableGlobalThrottling() {
        globalThrottlingEnabled = false;
        log.info("Global traffic throttling disabled");
    }

    /**
     * 启用特定协议的节流
     */
    public void enableProtocolThrottling(String protocolType) {
        protocolThrottlingEnabled.put(protocolType, true);
        log.warn("Traffic throttling enabled for protocol: {}", protocolType);
    }

    /**
     * 禁用特定协议的节流
     */
    public void disableProtocolThrottling(String protocolType) {
        protocolThrottlingEnabled.put(protocolType, false);
        log.info("Traffic throttling disabled for protocol: {}", protocolType);
    }

    /**
     * 获取流量统计信息
     */
    public Map<String, Object> getTrafficStatistics() {
        Map<String, Object> stats = new ConcurrentHashMap<>();
        stats.put("global", globalStats.toMap());
        stats.put("protocols", getProtocolStatsMap());
        stats.put("services", getServiceStatsMap());
        stats.put("globalThrottlingEnabled", globalThrottlingEnabled);
        stats.put("protocolThrottlingEnabled", protocolThrottlingEnabled);
        return stats;
    }

    private Map<String, Map<String, Object>> getProtocolStatsMap() {
        Map<String, Map<String, Object>> result = new ConcurrentHashMap<>();
        protocolStats.forEach((protocol, stat) -> {
            result.put(protocol, stat.toMap());
        });
        return result;
    }

    private Map<String, Map<String, Object>> getServiceStatsMap() {
        Map<String, Map<String, Object>> result = new ConcurrentHashMap<>();
        serviceStats.forEach((service, stat) -> {
            result.put(service, stat.toMap());
        });
        return result;
    }

    /**
     * 流量限制配置类
     */
    @Data
    private static class TrafficLimitConfig {
        private int messagesPerSecondLimit;
        private int bytesPerSecondLimit;
        private int burstSize;

        public TrafficLimitConfig(int messagesPerSecondLimit, int bytesPerSecondLimit, int burstSize) {
            this.messagesPerSecondLimit = messagesPerSecondLimit;
            this.bytesPerSecondLimit = bytesPerSecondLimit;
            this.burstSize = burstSize;
        }
    }

    /**
     * 流量统计类
     */
    private static class TrafficStats {
        private final AtomicInteger messageCount = new AtomicInteger(0);
        private final AtomicLong byteCount = new AtomicLong(0);
        private int messagesPerSecond = 0;
        private long bytesPerSecond = 0;
        private long lastResetTime = System.currentTimeMillis() / 1000;

        public AtomicInteger getMessageCount() {
            return messageCount;
        }

        public AtomicLong getByteCount() {
            return byteCount;
        }

        public int getMessagesPerSecond() {
            return messagesPerSecond;
        }

        public void setMessagesPerSecond(int messagesPerSecond) {
            this.messagesPerSecond = messagesPerSecond;
        }

        public long getBytesPerSecond() {
            return bytesPerSecond;
        }

        public void setBytesPerSecond(long bytesPerSecond) {
            this.bytesPerSecond = bytesPerSecond;
        }

        public long getLastResetTime() {
            return lastResetTime;
        }

        public void setLastResetTime(long lastResetTime) {
            this.lastResetTime = lastResetTime;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new ConcurrentHashMap<>();
            map.put("messagesPerSecond", messagesPerSecond);
            map.put("bytesPerSecond", bytesPerSecond);
            map.put("currentCount", messageCount.get());
            map.put("currentBytes", byteCount.get());
            return map;
        }
    }
}