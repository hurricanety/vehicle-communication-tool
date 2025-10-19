package com.vehicle.communication.diagnostic;

import com.vehicle.communication.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 日志查看器，用于管理和查看通信日志
 */
@Component
public class LogViewer {
    private static final Logger logger = LoggerFactory.getLogger(LogViewer.class);
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    
    // 使用线程安全的列表存储日志
    private final List<LogEntry> logEntries = new CopyOnWriteArrayList<>();
    private int maxLogEntries = 10000; // 默认最大日志条数

    /**
     * 添加日志条目
     */
    public void addLogEntry(Message message, LogLevel level, String details) {
        LogEntry entry = new LogEntry(
                LocalDateTime.now(),
                level,
                message,
                details
        );
        
        logEntries.add(entry);
        
        // 如果日志超过最大数量，删除最旧的日志
        if (logEntries.size() > maxLogEntries) {
            logEntries.remove(0);
        }
        
        // 根据日志级别记录到系统日志
        switch (level) {
            case ERROR:
                logger.error(entry.toString());
                break;
            case WARN:
                logger.warn(entry.toString());
                break;
            case INFO:
                logger.info(entry.toString());
                break;
            case DEBUG:
                logger.debug(entry.toString());
                break;
            default:
                logger.info(entry.toString());
        }
    }

    /**
     * 添加消息日志
     */
    public void logMessage(Message message) {
        String direction = message.getDirection() == Message.MessageDirection.INBOUND ? "[IN]" : "[OUT]";
        String details = String.format("%s %s %s -> %s %s", 
                direction, 
                message.getType(), 
                message.getSource(), 
                message.getDestination(),
                message.getStatus());
        
        addLogEntry(message, LogLevel.INFO, details);
    }

    /**
     * 添加错误日志
     */
    public void logError(Message message, String errorMessage) {
        addLogEntry(message, LogLevel.ERROR, "ERROR: " + errorMessage);
    }

    /**
     * 添加连接状态日志
     */
    public void logConnectionStatus(String protocol, String endpoint, boolean connected) {
        Message dummyMessage = new Message(); // 创建一个空消息用于记录
        dummyMessage.setProtocolType(protocol);
        
        String status = connected ? "CONNECTED" : "DISCONNECTED";
        String details = String.format("Connection to %s %s", endpoint, status);
        
        addLogEntry(dummyMessage, connected ? LogLevel.INFO : LogLevel.WARN, details);
    }

    /**
     * 获取所有日志
     */
    public List<LogEntry> getAllLogs() {
        return Collections.unmodifiableList(new ArrayList<>(logEntries));
    }

    /**
     * 根据过滤条件获取日志
     */
    public List<LogEntry> getFilteredLogs(Predicate<LogEntry> filter) {
        return logEntries.stream()
                .filter(filter)
                .collect(Collectors.toList());
    }

    /**
     * 根据协议类型过滤日志
     */
    public List<LogEntry> getLogsByProtocol(String protocolType) {
        return getFilteredLogs(entry -> entry.getMessage().getProtocolType().equals(protocolType));
    }

    /**
     * 根据日志级别过滤日志
     */
    public List<LogEntry> getLogsByLevel(LogLevel level) {
        return getFilteredLogs(entry -> entry.getLevel() == level);
    }

    /**
     * 根据时间范围过滤日志
     */
    public List<LogEntry> getLogsByTimeRange(LocalDateTime startTime, LocalDateTime endTime) {
        return getFilteredLogs(entry -> {
            LocalDateTime entryTime = entry.getTimestamp();
            return !entryTime.isBefore(startTime) && !entryTime.isAfter(endTime);
        });
    }

    /**
     * 清空所有日志
     */
    public void clearLogs() {
        logEntries.clear();
        logger.info("Logs cleared");
    }

    /**
     * 导出日志到文件
     */
    public void exportLogs(String filePath) {
        // 实现日志导出功能，可以导出为CSV、TXT等格式
        // 这里只是示例，实际实现需要使用文件操作
        logger.info("Exporting {} logs to {}", logEntries.size(), filePath);
        // TODO: 实现文件写入逻辑
    }

    // Getters and Setters
    public int getMaxLogEntries() {
        return maxLogEntries;
    }

    public void setMaxLogEntries(int maxLogEntries) {
        this.maxLogEntries = maxLogEntries;
        // 如果当前日志数超过新的最大值，删除多余的
        while (logEntries.size() > maxLogEntries) {
            logEntries.remove(0);
        }
    }

    /**
     * 日志条目类
     */
    public static class LogEntry {
        private final LocalDateTime timestamp;
        private final LogLevel level;
        private final Message message;
        private final String details;

        public LogEntry(LocalDateTime timestamp, LogLevel level, Message message, String details) {
            this.timestamp = timestamp;
            this.level = level;
            this.message = message;
            this.details = details;
        }

        // Getters
        public LocalDateTime getTimestamp() {
            return timestamp;
        }

        public String getFormattedTimestamp() {
            return timestamp.format(DATE_TIME_FORMATTER);
        }

        public LogLevel getLevel() {
            return level;
        }

        public Message getMessage() {
            return message;
        }

        public String getDetails() {
            return details;
        }

        @Override
        public String toString() {
            return String.format("[%s] %s %s", 
                    getFormattedTimestamp(), 
                    level, 
                    details);
        }
    }

    /**
     * 日志级别枚举
     */
    public enum LogLevel {
        DEBUG,
        INFO,
        WARN,
        ERROR
    }
}