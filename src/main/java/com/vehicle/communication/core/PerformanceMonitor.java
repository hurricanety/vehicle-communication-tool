package com.vehicle.communication.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 性能监控器
 * 监控系统性能指标，适合车载环境
 */
public class PerformanceMonitor {
    private static final Logger logger = LoggerFactory.getLogger(PerformanceMonitor.class);
    
    private final AtomicBoolean running = new AtomicBoolean(false);
    
    // 性能指标
    private final AtomicLong messagesSent = new AtomicLong(0);
    private final AtomicLong messagesReceived = new AtomicLong(0);
    private final AtomicLong errors = new AtomicLong(0);
    private final AtomicLong startTime = new AtomicLong(0);
    
    // 协议性能统计
    private final Map<String, AtomicLong> protocolStats = new ConcurrentHashMap<>();
    
    public PerformanceMonitor() {
        // 初始化协议统计
        protocolStats.put("SOME_IP", new AtomicLong(0));
        protocolStats.put("DO_IP", new AtomicLong(0));
        protocolStats.put("TSN", new AtomicLong(0));
    }
    
    /**
     * 启动性能监控
     */
    public void start() {
        if (running.compareAndSet(false, true)) {
            startTime.set(System.currentTimeMillis());
            logger.info("Performance monitor started");
        }
    }
    
    /**
     * 停止性能监控
     */
    public void stop() {
        if (running.compareAndSet(true, false)) {
            logger.info("Performance monitor stopped");
        }
    }
    
    /**
     * 记录消息发送
     */
    public void recordMessageSent() {
        if (running.get()) {
            messagesSent.incrementAndGet();
        }
    }
    
    /**
     * 记录消息接收
     */
    public void recordMessageReceived() {
        if (running.get()) {
            messagesReceived.incrementAndGet();
        }
    }
    
    /**
     * 记录错误
     */
    public void recordError() {
        if (running.get()) {
            errors.incrementAndGet();
        }
    }
    
    /**
     * 记录协议消息
     */
    public void recordProtocolMessage(String protocolType) {
        if (running.get()) {
            AtomicLong counter = protocolStats.get(protocolType);
            if (counter != null) {
                counter.incrementAndGet();
            }
        }
    }
    
    /**
     * 获取性能统计
     */
    public Map<String, Object> getStatistics() {
        Map<String, Object> stats = new ConcurrentHashMap<>();
        
        long uptime = System.currentTimeMillis() - startTime.get();
        long totalMessages = messagesSent.get() + messagesReceived.get();
        
        stats.put("uptime", uptime);
        stats.put("messagesSent", messagesSent.get());
        stats.put("messagesReceived", messagesReceived.get());
        stats.put("totalMessages", totalMessages);
        stats.put("errors", errors.get());
        
        // 计算消息速率
        if (uptime > 0) {
            double messagesPerSecond = (double) totalMessages / (uptime / 1000.0);
            stats.put("messagesPerSecond", messagesPerSecond);
        }
        
        // 错误率
        if (totalMessages > 0) {
            double errorRate = (double) errors.get() / totalMessages * 100;
            stats.put("errorRate", errorRate);
        }
        
        // 协议统计
        Map<String, Long> protocolCounts = new ConcurrentHashMap<>();
        for (Map.Entry<String, AtomicLong> entry : protocolStats.entrySet()) {
            protocolCounts.put(entry.getKey(), entry.getValue().get());
        }
        stats.put("protocolStats", protocolCounts);
        
        return stats;
    }
    
    /**
     * 重置统计
     */
    public void reset() {
        messagesSent.set(0);
        messagesReceived.set(0);
        errors.set(0);
        startTime.set(System.currentTimeMillis());
        
        for (AtomicLong counter : protocolStats.values()) {
            counter.set(0);
        }
        
        logger.info("Performance statistics reset");
    }
    
    /**
     * 获取系统健康状态
     */
    public String getHealthStatus() {
        if (!running.get()) {
            return "STOPPED";
        }
        
        long totalMessages = messagesSent.get() + messagesReceived.get();
        long errorCount = errors.get();
        
        if (totalMessages == 0) {
            return "IDLE";
        }
        
        double errorRate = (double) errorCount / totalMessages * 100;
        
        if (errorRate < 1.0) {
            return "HEALTHY";
        } else if (errorRate < 5.0) {
            return "WARNING";
        } else {
            return "CRITICAL";
        }
    }
}


