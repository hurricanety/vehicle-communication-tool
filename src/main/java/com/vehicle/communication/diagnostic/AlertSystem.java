package com.vehicle.communication.diagnostic;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 错误告警系统，用于监控和报告系统异常
 */
@Component
public class AlertSystem {
    private static final Logger logger = LoggerFactory.getLogger(AlertSystem.class);
    
    // 告警监听器
    private final List<AlertListener> listeners = new CopyOnWriteArrayList<>();
    
    // 当前活跃的告警
    private final Map<String, Alert> activeAlerts = new HashMap<>();
    
    // 告警历史记录
    private final List<Alert> alertHistory = new CopyOnWriteArrayList<>();
    
    // 告警配置
    private final AlertConfig config = new AlertConfig();

    @Autowired
    private LogViewer logViewer;

    /**
     * 触发告警
     */
    public void triggerAlert(AlertSeverity severity, String alertType, String message, Throwable cause) {
        Alert alert = new Alert(
                generateAlertId(alertType, severity),
                severity,
                alertType,
                message,
                cause,
                LocalDateTime.now()
        );
        
        // 检查是否已经有相同的活跃告警
        String alertId = alert.getId();
        if (activeAlerts.containsKey(alertId) && !config.isAllowDuplicateAlerts()) {
            // 更新现有告警
            Alert existingAlert = activeAlerts.get(alertId);
            existingAlert.incrementCount();
            existingAlert.setLastOccurrence(LocalDateTime.now());
            alert = existingAlert;
        } else {
            // 添加新告警
            activeAlerts.put(alertId, alert);
            alertHistory.add(alert);
            
            // 记录日志
            logViewer.addLogEntry(null, mapSeverityToLogLevel(severity), "ALERT: " + alert.getDescription());
        }
        
        // 通知所有监听器
        notifyListeners(alert);
        
        logger.info("Alert triggered: {} - {}", severity, message);
    }

    /**
     * 清除告警
     */
    public void clearAlert(String alertId) {
        Alert alert = activeAlerts.remove(alertId);
        if (alert != null) {
            alert.setClearedAt(LocalDateTime.now());
            alert.setStatus(AlertStatus.CLEARED);
            
            // 通知所有监听器
            notifyListeners(alert);
            
            logger.info("Alert cleared: {}", alertId);
        }
    }

    /**
     * 清除所有告警
     */
    public void clearAllAlerts() {
        List<Alert> alertsToClear = new ArrayList<>(activeAlerts.values());
        activeAlerts.clear();
        
        for (Alert alert : alertsToClear) {
            alert.setClearedAt(LocalDateTime.now());
            alert.setStatus(AlertStatus.CLEARED);
            notifyListeners(alert);
        }
        
        logger.info("All alerts cleared");
    }

    /**
     * 添加告警监听器
     */
    public void addListener(AlertListener listener) {
        listeners.add(listener);
    }

    /**
     * 移除告警监听器
     */
    public void removeListener(AlertListener listener) {
        listeners.remove(listener);
    }

    /**
     * 通知所有监听器
     */
    private void notifyListeners(Alert alert) {
        for (AlertListener listener : listeners) {
            try {
                listener.onAlert(alert);
            } catch (Exception e) {
                logger.error("Error notifying alert listener", e);
            }
        }
    }

    /**
     * 生成告警ID
     */
    private String generateAlertId(String alertType, AlertSeverity severity) {
        return alertType + ":" + severity;
    }

    /**
     * 将告警级别映射到日志级别
     */
    private LogViewer.LogLevel mapSeverityToLogLevel(AlertSeverity severity) {
        switch (severity) {
            case CRITICAL:
            case ERROR:
                return LogViewer.LogLevel.ERROR;
            case WARNING:
                return LogViewer.LogLevel.WARN;
            case INFO:
                return LogViewer.LogLevel.INFO;
            default:
                return LogViewer.LogLevel.INFO;
        }
    }

    // Getters
    public List<Alert> getActiveAlerts() {
        return new ArrayList<>(activeAlerts.values());
    }

    public List<Alert> getAlertHistory() {
        return alertHistory;
    }

    public AlertConfig getConfig() {
        return config;
    }

    /**
     * 告警配置类
     */
    public static class AlertConfig {
        private boolean allowDuplicateAlerts = false;
        private boolean enableSoundAlerts = false;
        private boolean enableVisualAlerts = true;
        private int maxAlertHistory = 1000;

        // Getters and Setters
        public boolean isAllowDuplicateAlerts() {
            return allowDuplicateAlerts;
        }

        public void setAllowDuplicateAlerts(boolean allowDuplicateAlerts) {
            this.allowDuplicateAlerts = allowDuplicateAlerts;
        }

        public boolean isEnableSoundAlerts() {
            return enableSoundAlerts;
        }

        public void setEnableSoundAlerts(boolean enableSoundAlerts) {
            this.enableSoundAlerts = enableSoundAlerts;
        }

        public boolean isEnableVisualAlerts() {
            return enableVisualAlerts;
        }

        public void setEnableVisualAlerts(boolean enableVisualAlerts) {
            this.enableVisualAlerts = enableVisualAlerts;
        }

        public int getMaxAlertHistory() {
            return maxAlertHistory;
        }

        public void setMaxAlertHistory(int maxAlertHistory) {
            this.maxAlertHistory = maxAlertHistory;
        }
    }

    /**
     * 告警类
     */
    public static class Alert {
        private final String id;
        private final AlertSeverity severity;
        private final String type;
        private final String description;
        private final Throwable cause;
        private final LocalDateTime createdAt;
        private LocalDateTime lastOccurrence;
        private LocalDateTime clearedAt;
        private AlertStatus status = AlertStatus.ACTIVE;
        private int occurrenceCount = 1;

        public Alert(String id, AlertSeverity severity, String type, String description, Throwable cause, LocalDateTime createdAt) {
            this.id = id;
            this.severity = severity;
            this.type = type;
            this.description = description;
            this.cause = cause;
            this.createdAt = createdAt;
            this.lastOccurrence = createdAt;
        }

        // Getters and Setters
        public String getId() {
            return id;
        }

        public AlertSeverity getSeverity() {
            return severity;
        }

        public String getType() {
            return type;
        }

        public String getDescription() {
            return description;
        }

        public Throwable getCause() {
            return cause;
        }

        public LocalDateTime getCreatedAt() {
            return createdAt;
        }

        public LocalDateTime getLastOccurrence() {
            return lastOccurrence;
        }

        public void setLastOccurrence(LocalDateTime lastOccurrence) {
            this.lastOccurrence = lastOccurrence;
        }

        public LocalDateTime getClearedAt() {
            return clearedAt;
        }

        public void setClearedAt(LocalDateTime clearedAt) {
            this.clearedAt = clearedAt;
        }

        public AlertStatus getStatus() {
            return status;
        }

        public void setStatus(AlertStatus status) {
            this.status = status;
        }

        public int getOccurrenceCount() {
            return occurrenceCount;
        }

        public void incrementCount() {
            this.occurrenceCount++;
        }

        @Override
        public String toString() {
            return String.format("[%s] %s: %s (Occurrences: %d)",
                    severity, type, description, occurrenceCount);
        }
    }

    /**
     * 告警严重级别枚举
     */
    public enum AlertSeverity {
        INFO,
        WARNING,
        ERROR,
        CRITICAL
    }

    /**
     * 告警状态枚举
     */
    public enum AlertStatus {
        ACTIVE,
        CLEARED
    }

    /**
     * 告警监听器接口
     */
    public interface AlertListener {
        void onAlert(Alert alert);
    }
}