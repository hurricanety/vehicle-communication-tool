package com.vehicle.communication.api;

import com.vehicle.communication.message.Message;
import com.vehicle.communication.message.MessageRouter;
import com.vehicle.communication.diagnostic.LogViewer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 消息管理REST API控制器
 */
@RestController
@RequestMapping("/api/messages")
public class MessageApiController {
    
    @Autowired
    private MessageRouter messageRouter;
    
    @Autowired
    private LogViewer logViewer;

    /**
     * 发送消息
     */
    @PostMapping("/send")
    public ResponseEntity<?> sendMessage(@RequestBody Message message) {
        try {
            // 设置消息ID和时间戳（如果未设置）
            if (message.getMessageId() == null || message.getMessageId().isEmpty()) {
                message.setMessageId(UUID.randomUUID().toString());
            }
            if (message.getTimestamp() == null) {
                message.setTimestamp(System.currentTimeMillis());
            }
            
            // 发送消息
            messageRouter.sendMessage(message);
            
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "messageId", message.getMessageId(),
                    "timestamp", message.getTimestamp()
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to send message",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 发送消息并等待响应
     */
    @PostMapping("/send-and-wait")
    public ResponseEntity<?> sendAndWait(
            @RequestBody Message message,
            @RequestParam(defaultValue = "5000") long timeoutMs) {
        try {
            // 设置消息ID和时间戳
            if (message.getMessageId() == null || message.getMessageId().isEmpty()) {
                message.setMessageId(UUID.randomUUID().toString());
            }
            if (message.getTimestamp() == null) {
                message.setTimestamp(System.currentTimeMillis());
            }
            
            // 创建响应Future
            CompletableFuture<Message> responseFuture = new CompletableFuture<>();
            String correlationId = message.getMessageId();
            
            // 注册响应处理器
            messageRouter.registerResponseHandler(correlationId, responseFuture::complete);
            
            try {
                // 发送消息
                messageRouter.sendMessage(message);
                
                // 等待响应
                Message response = responseFuture.get(timeoutMs, TimeUnit.MILLISECONDS);
                
                return ResponseEntity.ok(Map.of(
                        "success", true,
                        "requestId", message.getMessageId(),
                        "response", response
                ));
            } finally {
                // 清理响应处理器
                messageRouter.unregisterResponseHandler(correlationId);
            }
        } catch (java.util.concurrent.TimeoutException e) {
            return ResponseEntity.status(HttpStatus.REQUEST_TIMEOUT).body(Map.of(
                    "error", "Timeout waiting for response",
                    "messageId", message.getMessageId()
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to send and wait for message",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 获取消息日志
     */
    @GetMapping("/logs")
    public ResponseEntity<?> getMessageLogs(
            @RequestParam(required = false) String protocolType,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            @RequestParam(required = false) String level,
            @RequestParam(defaultValue = "100") int limit) {
        try {
            List<LogViewer.LogEntry> logs;
            
            if (protocolType != null) {
                logs = logViewer.getLogsByProtocol(protocolType);
            } else if (level != null) {
                LogViewer.LogLevel logLevel = LogViewer.LogLevel.valueOf(level.toUpperCase());
                logs = logViewer.getLogsByLevel(logLevel);
            } else if (startTime != null && endTime != null) {
                LocalDateTime start = LocalDateTime.parse(startTime);
                LocalDateTime end = LocalDateTime.parse(endTime);
                logs = logViewer.getLogsByTimeRange(start, end);
            } else {
                logs = logViewer.getAllLogs();
            }
            
            // 限制返回数量
            if (logs.size() > limit) {
                logs = logs.subList(0, limit);
            }
            
            return ResponseEntity.ok(Map.of(
                    "total", logs.size(),
                    "logs", logs
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to retrieve message logs",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 清空消息日志
     */
    @DeleteMapping("/logs")
    public ResponseEntity<?> clearMessageLogs() {
        try {
            logViewer.clearLogs();
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Message logs cleared successfully"
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to clear message logs",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 导出消息日志
     */
    @PostMapping("/logs/export")
    public ResponseEntity<?> exportMessageLogs(@RequestParam String filePath) {
        try {
            logViewer.exportLogs(filePath);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "filePath", filePath
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to export message logs",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 获取系统状态
     */
    @GetMapping("/status")
    public ResponseEntity<?> getStatus() {
        try {
            Map<String, Object> status = messageRouter.getStatus();
            return ResponseEntity.ok(status);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to retrieve system status",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 注册消息监听器（WebSocket连接将在前端实现）
     * 这里提供一个REST端点用于检查监听器状态
     */
    @GetMapping("/listeners")
    public ResponseEntity<?> getListeners() {
        try {
            Map<String, Object> listenersInfo = messageRouter.getListenersInfo();
            return ResponseEntity.ok(listenersInfo);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to retrieve listeners information",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 手动触发事件
     */
    @PostMapping("/trigger-event")
    public ResponseEntity<?> triggerEvent(
            @RequestParam String eventType,
            @RequestBody Map<String, Object> eventData) {
        try {
            messageRouter.triggerEvent(eventType, eventData);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "eventType", eventType
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to trigger event",
                    "message", e.getMessage()
            ));
        }
    }
}