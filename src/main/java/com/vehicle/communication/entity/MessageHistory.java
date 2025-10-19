package com.vehicle.communication.entity;

import com.vehicle.communication.message.Message;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;

import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * 消息历史记录实体
 */
@Entity
@Table(name = "message_history")
@Data
public class MessageHistory {

    @Id
    @Column(name = "message_id", nullable = false, length = 36)
    private String messageId;

    @Column(name = "protocol_type", nullable = false, length = 50)
    private String protocolType;

    @Column(name = "direction", nullable = false, length = 20)
    private String direction;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "payload", columnDefinition = "BLOB")
    private byte[] payload;

    @Column(name = "source", length = 100)
    private String source;

    @Column(name = "destination", length = 100)
    private String destination;

    @Column(name = "timestamp", nullable = false)
    @CreationTimestamp
    private LocalDateTime timestamp;

    @Column(name = "response_time_ms")
    private Long responseTimeMs;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    /**
     * 从Message对象创建MessageHistory
     */
    public static MessageHistory fromMessage(Message message) {
        MessageHistory history = new MessageHistory();
        history.setMessageId(message.getMessageId());
        history.setProtocolType(message.getProtocolType());
        history.setDirection(message.getDirection().name());
        history.setStatus(message.getStatus().name());
        history.setPayload(message.getPayload());
        history.setSource(message.getSource());
        history.setDestination(message.getDestination());
        history.setTimestamp(message.getTimestamp());
        history.setResponseTimeMs(message.getResponseTimeMs());
        history.setErrorMessage(message.getErrorMessage());
        return history;
    }

    /**
     * 转换回Message对象
     */
    public Message toMessage() {
        Message message = new Message();
        message.setMessageId(messageId);
        message.setProtocolType(protocolType);
        message.setDirection(Message.MessageDirection.valueOf(direction));
        message.setStatus(Message.MessageStatus.valueOf(status));
        message.setPayload(payload);
        message.setSource(source);
        message.setDestination(destination);
        message.setTimestamp(timestamp);
        message.setResponseTimeMs(responseTimeMs);
        message.setErrorMessage(errorMessage);
        return message;
    }
}