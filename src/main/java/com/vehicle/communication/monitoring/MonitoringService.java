package com.vehicle.communication.monitoring;

import com.vehicle.communication.message.Message;
import com.vehicle.communication.message.Message.MessageStatus;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 监控服务
 * 提供系统运行状态监控、性能统计和告警功能
 */
@Service
@Slf4j
public class MonitoringService {

    // 系统状态监控
    private final SystemStatusMonitor systemMonitor = new SystemStatusMonitor();
    
    // 消息监控
    private final MessageMonitor messageMonitor = new MessageMonitor();
    
    // 连接监控
    private final ConnectionMonitor connectionMonitor = new ConnectionMonitor();
    
    // 告警管理器
    private final AlertManager alertManager = new AlertManager();
    
    // 历史数据存储
    private final HistoryStore historyStore = new HistoryStore();
    
    // 定时任务调度器
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(3);

    @Autowired
    public MonitoringService() {
        // 启动定期监控任务
        startMonitoringTasks();
        log.info("Monitoring service initialized");
    }

    /**
     * 启动监控任务
     */
    private void startMonitoringTasks() {
        // 每5秒检查系统状态
        scheduler.scheduleAtFixedRate(this::checkSystemStatus, 5, 5, TimeUnit.SECONDS);
        
        // 每分钟生成性能报告
        scheduler.scheduleAtFixedRate(this::generatePerform anceReport, 60, 60, TimeUnit.SECONDS);
        
        // 每小时清理历史数据
        scheduler.scheduleAtFixedRate(this::cleanupHistory, 3600, 3600, TimeUnit.SECONDS);
    }

    /**
     * 记录消息发送
     */
    public void recordMessageSent(Message message) {
        messageMonitor.recordSent(message);
        historyStore.storeMessage(message);
    }

    /**
     * 记录消息接收
     */
    public void recordMessageReceived(Message message) {
        messageMonitor.recordReceived(message);
        historyStore.storeMessage(message);
    }

    /**
     * 记录消息错误
     */
    public void recordMessageError(Message message, Exception e) {
        messageMonitor.recordError(message);
        alertManager.createAlert(AlertLevel.ERROR, 
                               "MESSAGE_PROCESSING_ERROR",
                               "Error processing message: " + message.getMessageId(),
                               e.getMessage());
    }

    /**
     * 更新连接状态
     */
    public void updateConnectionStatus(String protocolType, String endpoint, boolean connected) {
        connectionMonitor.updateStatus(protocolType, endpoint, connected);
        
        if (!connected) {
            alertManager.createAlert(AlertLevel.WARNING,
                                   "CONNECTION_LOST",
                                   "Connection lost: " + protocolType + " - " + endpoint,
                                   "Reconnecting...");
        }
    }

    /**
     * 记录协议处理时间
     */
    public void recordProcessingTime(String protocolType, long processingTimeMs) {
        messageMonitor.recordProcessingTime(protocolType, processingTimeMs);
        
        // 检查是否超过阈值
        if (processingTimeMs > getProcessingTimeThreshold(protocolType)) {
            alertManager.createAlert(AlertLevel.WARNING,
                                   "SLOW_PROCESSING",
                                   "Slow processing for " + protocolType + ": " + processingTimeMs + "ms",
                                   "Consider optimizing protocol handler");
        }
    }

    /**
     * 检查系统状态
     */
    private void checkSystemStatus() {
        // 检查队列状态
        Map<String, Integer> queueStatus = systemMonitor.getQueueStatus();
        if (queueStatus != null) {
            queueStatus.forEach((queueName, size) -> {
                if (size > getQueueThreshold(queueName)) {
                    alertManager.createAlert(AlertLevel.WARNING,
                                           "QUEUE_HIGH_LOAD",
                                           "Queue high load: " + queueName + " - " + size + " messages",
                                           "System might be overloaded");
                }
            });
        }
        
        // 检查错误率
        double errorRate = messageMonitor.getErrorRate();
        if (errorRate > 0.05) { // 5% 错误率阈值
            alertManager.createAlert(AlertLevel.WARNING,
                                   "HIGH_ERROR_RATE",
                                   "High error rate detected: " + String.format("%.2f%%", errorRate * 100),
                                   "Check system for issues");
        }
        
        // 检查连接状态
        List<String> disconnectedEndpoints = connectionMonitor.getDisconnectedEndpoints();
        if (!disconnectedEndpoints.isEmpty() && disconnectedEndpoints.size() > connectionMonitor.getTotalEndpoints() * 0.3) {
            alertManager.createAlert(AlertLevel.ERROR,
                                   "MULTIPLE_CONNECTIONS_LOST",
                                   "Multiple connections lost: " + disconnectedEndpoints.size(),
                                   "Possible network issue or service outage");
        }
    }

    /**
     * 生成性能报告
     */
    private void generatePerformanceReport() {
        PerformanceReport report = new PerformanceReport();
        report.setTimestamp(LocalDateTime.now());
        report.setMessageStats(messageMonitor.getMessageStats());
        report.setConnectionStats(connectionMonitor.getConnectionStats());
        report.setQueueStats(systemMonitor.getQueueStatus());
        report.setSystemStats(systemMonitor.getSystemStats());
        
        // 存储报告
        historyStore.storePerformanceReport(report);
        
        // 记录日志
        log.info("Performance report generated: {} messages processed, {} connections active",
                report.getMessageStats().getTotalMessages(),
                report.getConnectionStats().getActiveConnections());
    }

    /**
     * 清理历史数据
     */
    private void cleanupHistory() {
        historyStore.cleanupOldData();
    }

    /**
     * 获取队列阈值
     */
    private int getQueueThreshold(String queueName) {
        // 根据队列类型返回不同的阈值
        switch (queueName) {
            case "inboundQueue":
            case "outboundQueue":
                return 5000;
            default:
                return 1000;
        }
    }

    /**
     * 获取处理时间阈值
     */
    private long getProcessingTimeThreshold(String protocolType) {
        // 根据协议类型返回不同的处理时间阈值
        switch (protocolType) {
            case "TSN":
                return 10; // 10ms for time-sensitive protocols
            case "DO_IP":
                return 50; // 50ms for diagnostic protocols
            case "SOME_IP":
            case "DDS":
            default:
                return 100; // 100ms for other protocols
        }
    }

    /**
     * 获取当前系统状态
     */
    public SystemStatus getCurrentStatus() {
        SystemStatus status = new SystemStatus();
        status.setTimestamp(LocalDateTime.now());
        status.setMessageStats(messageMonitor.getMessageStats());
        status.setConnectionStats(connectionMonitor.getConnectionStats());
        status.setQueueStats(systemMonitor.getQueueStatus());
        status.setActiveAlerts(alertManager.getActiveAlerts(10));
        return status;
    }

    /**
     * 获取历史告警
     */
    public List<Alert> getAlerts(int limit, AlertLevel minLevel) {
        return alertManager.getAlerts(limit, minLevel);
    }

    /**
     * 获取历史性能报告
     */
    public List<PerformanceReport> getPerformanceHistory(int limit) {
        return historyStore.getPerformanceReports(limit);
    }

    /**
     * 系统状态
     */
    @Data
    public static class SystemStatus {
        private LocalDateTime timestamp;
        private MessageStats messageStats;
        private ConnectionStats connectionStats;
        private Map<String, Integer> queueStats;
        private List<Alert> activeAlerts;
    }

    /**
     * 性能报告
     */
    @Data
    public static class PerformanceReport {
        private LocalDateTime timestamp;
        private MessageStats messageStats;
        private ConnectionStats connectionStats;
        private Map<String, Integer> queueStats;
        private Map<String, Object> systemStats;
    }

    /**
     * 消息统计
     */
    @Data
    public static class MessageStats {
        private long totalMessages;
        private long sentMessages;
        private long receivedMessages;
        private long errorMessages;
        private double errorRate;
        private Map<String, Long> protocolDistribution;
        private Map<String, Double> avgProcessingTime;
    }

    /**
     * 连接统计
     */
    @Data
    public static class ConnectionStats {
        private int totalEndpoints;
        private int activeConnections;
        private int inactiveConnections;
        private Map<String, Integer> protocolConnections;
    }

    /**
     * 告警级别
     */
    public enum AlertLevel {
        INFO,
        WARNING,
        ERROR,
        CRITICAL
    }

    /**
     * 告警
     */
    @Data
    public static class Alert {
        private final String alertId;
        private final AlertLevel level;
        private final String type;
        private final String message;
        private final String details;
        private final LocalDateTime timestamp;
        private boolean acknowledged;
        private String acknowledgedBy;
        private LocalDateTime acknowledgedTime;
    }

    // ===== 内部实现类 =====

    /**
     * 系统状态监控器
     */
    private static class SystemStatusMonitor {
        private final Map<String, Integer> queueStatus = new ConcurrentHashMap<>();
        private final Map<String, Object> systemStats = new ConcurrentHashMap<>();

        public Map<String, Integer> getQueueStatus() {
            return new HashMap<>(queueStatus);
        }

        public void updateQueueStatus(String queueName, int size) {
            queueStatus.put(queueName, size);
        }

        public Map<String, Object> getSystemStats() {
            // 添加系统运行时间等信息
            systemStats.put("uptime", System.currentTimeMillis() / 1000);
            systemStats.put("memoryUsage", Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
            return new HashMap<>(systemStats);
        }
    }

    /**
     * 消息监控器
     */
    private static class MessageMonitor {
        private final AtomicLong totalMessages = new AtomicLong(0);
        private final AtomicLong sentMessages = new AtomicLong(0);
        private final AtomicLong receivedMessages = new AtomicLong(0);
        private final AtomicLong errorMessages = new AtomicLong(0);
        private final Map<String, AtomicLong> protocolDistribution = new ConcurrentHashMap<>();
        private final Map<String, ProcessingTimeStats> processingTimeStats = new ConcurrentHashMap<>();

        public void recordSent(Message message) {
            totalMessages.incrementAndGet();
            sentMessages.incrementAndGet();
            updateProtocolDistribution(message.getProtocolType());
        }

        public void recordReceived(Message message) {
            totalMessages.incrementAndGet();
            receivedMessages.incrementAndGet();
            updateProtocolDistribution(message.getProtocolType());
        }

        public void recordError(Message message) {
            errorMessages.incrementAndGet();
        }

        public void recordProcessingTime(String protocolType, long timeMs) {
            ProcessingTimeStats stats = processingTimeStats.computeIfAbsent(protocolType, 
                                                                          k -> new ProcessingTimeStats());
            stats.addProcessingTime(timeMs);
        }

        private void updateProtocolDistribution(String protocolType) {
            protocolDistribution.computeIfAbsent(protocolType, 
                                               k -> new AtomicLong(0)).incrementAndGet();
        }

        public MessageStats getMessageStats() {
            MessageStats stats = new MessageStats();
            stats.setTotalMessages(totalMessages.get());
            stats.setSentMessages(sentMessages.get());
            stats.setReceivedMessages(receivedMessages.get());
            stats.setErrorMessages(errorMessages.get());
            stats.setErrorRate(totalMessages.get() > 0 ? 
                             (double) errorMessages.get() / totalMessages.get() : 0);
            
            // 转换协议分布
            Map<String, Long> distribution = new HashMap<>();
            protocolDistribution.forEach((protocol, count) -> 
                                        distribution.put(protocol, count.get()));
            stats.setProtocolDistribution(distribution);
            
            // 计算平均处理时间
            Map<String, Double> avgTimes = new HashMap<>();
            processingTimeStats.forEach((protocol, statsObj) -> 
                                      avgTimes.put(protocol, statsObj.getAverageTime()));
            stats.setAvgProcessingTime(avgTimes);
            
            return stats;
        }

        public double getErrorRate() {
            long total = totalMessages.get();
            return total > 0 ? (double) errorMessages.get() / total : 0;
        }

        @Data
        private static class ProcessingTimeStats {
            private final AtomicLong totalTime = new AtomicLong(0);
            private final AtomicLong count = new AtomicLong(0);
            private final AtomicLong maxTime = new AtomicLong(0);

            public void addProcessingTime(long timeMs) {
                totalTime.addAndGet(timeMs);
                count.incrementAndGet();
                maxTime.updateAndGet(currentMax -> Math.max(currentMax, timeMs));
            }

            public double getAverageTime() {
                long cnt = count.get();
                return cnt > 0 ? (double) totalTime.get() / cnt : 0;
            }
        }
    }

    /**
     * 连接监控器
     */
    private static class ConnectionMonitor {
        private final Map<String, Boolean> endpointStatus = new ConcurrentHashMap<>();
        private final Map<String, AtomicInteger> protocolConnections = new ConcurrentHashMap<>();

        public void updateStatus(String protocolType, String endpoint, boolean connected) {
            String key = protocolType + ":" + endpoint;
            boolean wasConnected = endpointStatus.getOrDefault(key, false);
            endpointStatus.put(key, connected);

            // 更新协议连接计数
            AtomicInteger count = protocolConnections.computeIfAbsent(protocolType, 
                                                                    k -> new AtomicInteger(0));
            if (connected && !wasConnected) {
                count.incrementAndGet();
            } else if (!connected && wasConnected) {
                count.updateAndGet(c -> Math.max(0, c - 1));
            }
        }

        public List<String> getDisconnectedEndpoints() {
            List<String> disconnected = new ArrayList<>();
            endpointStatus.forEach((endpoint, connected) -> {
                if (!connected) {
                    disconnected.add(endpoint);
                }
            });
            return disconnected;
        }

        public int getTotalEndpoints() {
            return endpointStatus.size();
        }

        public ConnectionStats getConnectionStats() {
            ConnectionStats stats = new ConnectionStats();
            stats.setTotalEndpoints(endpointStatus.size());
            
            int activeCount = 0;
            for (Boolean connected : endpointStatus.values()) {
                if (connected) {
                    activeCount++;
                }
            }
            
            stats.setActiveConnections(activeCount);
            stats.setInactiveConnections(endpointStatus.size() - activeCount);
            
            // 转换协议连接数
            Map<String, Integer> connections = new HashMap<>();
            protocolConnections.forEach((protocol, count) -> 
                                      connections.put(protocol, count.get()));
            stats.setProtocolConnections(connections);
            
            return stats;
        }
    }

    /**
     * 告警管理器
     */
    private static class AlertManager {
        private final List<Alert> alerts = Collections.synchronizedList(new ArrayList<>());

        public void createAlert(AlertLevel level, String type, String message, String details) {
            Alert alert = new Alert(
                UUID.randomUUID().toString(),
                level,
                type,
                message,
                details,
                LocalDateTime.now(),
                false,
                null,
                null
            );
            alerts.add(alert);
            
            // 日志记录告警
            switch (level) {
                case INFO:
                    log.info("[ALERT] {}: {}", type, message);
                    break;
                case WARNING:
                    log.warn("[ALERT] {}: {}", type, message);
                    break;
                case ERROR:
                case CRITICAL:
                    log.error("[ALERT] {}: {} - {}", type, message, details);
                    break;
            }
        }

        public List<Alert> getActiveAlerts(int limit) {
            List<Alert> active = new ArrayList<>();
            synchronized (alerts) {
                for (int i = alerts.size() - 1; i >= 0 && active.size() < limit; i--) {
                    Alert alert = alerts.get(i);
                    if (!alert.isAcknowledged()) {
                        active.add(alert);
                    }
                }
            }
            return active;
        }

        public List<Alert> getAlerts(int limit, AlertLevel minLevel) {
            List<Alert> result = new ArrayList<>();
            synchronized (alerts) {
                for (int i = alerts.size() - 1; i >= 0 && result.size() < limit; i--) {
                    Alert alert = alerts.get(i);
                    if (alert.getLevel().ordinal() >= minLevel.ordinal()) {
                        result.add(alert);
                    }
                }
            }
            return result;
        }
    }

    /**
     * 历史数据存储
     */
    private static class HistoryStore {
        private final List<Message> recentMessages = Collections.synchronizedList(new ArrayList<>());
        private final List<PerformanceReport> performanceReports = Collections.synchronizedList(new ArrayList<>());
        private final int maxRecentMessages = 10000;
        private final int maxReports = 1000;

        public void storeMessage(Message message) {
            synchronized (recentMessages) {
                recentMessages.add(message);
                if (recentMessages.size() > maxRecentMessages) {
                    recentMessages.remove(0);
                }
            }
        }

        public void storePerformanceReport(PerformanceReport report) {
            synchronized (performanceReports) {
                performanceReports.add(report);
                if (performanceReports.size() > maxReports) {
                    performanceReports.remove(0);
                }
            }
        }

        public List<PerformanceReport> getPerformanceReports(int limit) {
            List<PerformanceReport> result = new ArrayList<>();
            synchronized (performanceReports) {
                for (int i = performanceReports.size() - 1; i >= 0 && result.size() < limit; i--) {
                    result.add(performanceReports.get(i));
                }
            }
            return result;
        }

        public void cleanupOldData() {
            // 清理超过24小时的消息
            LocalDateTime cutoffTime = LocalDateTime.now().minusHours(24);
            synchronized (recentMessages) {
                recentMessages.removeIf(msg -> msg.getTimestamp().isBefore(cutoffTime));
            }
            
            // 清理超过7天的报告
            cutoffTime = LocalDateTime.now().minusDays(7);
            synchronized (performanceReports) {
                performanceReports.removeIf(report -> report.getTimestamp().isBefore(cutoffTime));
            }
        }
    }
}