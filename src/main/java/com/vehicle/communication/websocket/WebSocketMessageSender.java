package com.vehicle.communication.websocket;

import com.vehicle.communication.message.Message;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * WebSocket消息发送器，用于向客户端实时推送消息
 */
@Component
@Slf4j
public class WebSocketMessageSender {

    @Autowired
    private SimpMessagingTemplate messagingTemplate;

    /**
     * 广播消息到所有客户端
     */
    public void broadcastMessage(Message message) {
        try {
            messagingTemplate.convertAndSend("/topic/messages", message);
            log.debug("Broadcast message: {}", message.getMessageId());
        } catch (Exception e) {
            log.error("Failed to broadcast message", e);
        }
    }

    /**
     * 发送消息到特定用户
     */
    public void sendToUser(String username, Message message) {
        try {
            messagingTemplate.convertAndSendToUser(username, "/queue/messages", message);
            log.debug("Send message to user {}: {}", username, message.getMessageId());
        } catch (Exception e) {
            log.error("Failed to send message to user: {}", username, e);
        }
    }

    /**
     * 广播系统状态更新
     */
    public void broadcastSystemStatus(Map<String, Object> status) {
        try {
            messagingTemplate.convertAndSend("/topic/system/status", status);
            log.debug("Broadcast system status update");
        } catch (Exception e) {
            log.error("Failed to broadcast system status", e);
        }
    }

    /**
     * 广播日志更新
     */
    public void broadcastLogEntry(Object logEntry) {
        try {
            messagingTemplate.convertAndSend("/topic/logs", logEntry);
        } catch (Exception e) {
            log.error("Failed to broadcast log entry", e);
        }
    }

    /**
     * 广播告警信息
     */
    public void broadcastAlert(Object alert) {
        try {
            messagingTemplate.convertAndSend("/topic/alerts", alert);
            log.debug("Broadcast alert");
        } catch (Exception e) {
            log.error("Failed to broadcast alert", e);
        }
    }

    /**
     * 广播断言结果
     */
    public void broadcastAssertionResult(Object result) {
        try {
            messagingTemplate.convertAndSend("/topic/assertions", result);
        } catch (Exception e) {
            log.error("Failed to broadcast assertion result", e);
        }
    }
}