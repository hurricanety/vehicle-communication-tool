package com.vehicle.communication.message;

import lombok.Data;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 消息基类
 */
@Data
public class Message {
    /**
     * 消息唯一标识符
     */
    private String messageId;
    
    /**
     * 协议类型
     */
    private String protocolType;
    
    /**
     * 服务ID
     */
    private long serviceId;
    
    /**
     * 实例ID
     */
    private long instanceId;
    
    /**
     * 方法ID
     */
    private long methodId;
    
    /**
     * 消息负载数据
     */
    private byte[] payload;
    
    /**
     * 消息类型
     */
    private MessageType type;
    
    /**
     * 消息方向
     */
    private MessageDirection direction;
    
    /**
     * 消息状态
     */
    private MessageStatus status;
    
    /**
     * 消息时间戳
     */
    private LocalDateTime timestamp;
    
    /**
     * 消息来源
     */
    private String source;
    
    /**
     * 消息目的地
     */
    private String destination;
    
    /**
     * 关联ID，用于关联请求和响应
     */
    private long correlationId;
    
    /**
     * 消息主题（用于DDS协议）
     */
    private String topic;
    
    /**
     * 协议参数映射
     */
    private Map<String, Object> protocolParams = new ConcurrentHashMap<>();

    public Message() {
        this.messageId = UUID.randomUUID().toString();
        this.timestamp = LocalDateTime.now();
        this.status = MessageStatus.SENT;
    }
    
    /**
     * 设置协议参数
     */
    public void setProtocolParam(String key, Object value) {
        this.protocolParams.put(key, value);
    }
    
    /**
     * 获取协议参数
     */
    public Object getProtocolParam(String key) {
        return this.protocolParams.get(key);
    }
    
    /**
     * 获取协议参数（带类型转换）
     */
    @SuppressWarnings("unchecked")
    public <T> T getProtocolParam(String key, Class<T> type, T defaultValue) {
        Object value = this.protocolParams.get(key);
        if (value != null && type.isInstance(value)) {
            return (T) value;
        }
        return defaultValue;
    }

    /**
     * 消息类型枚举
     */
    public enum MessageType {
        REQUEST,
        RESPONSE,
        NOTIFICATION,
        EVENT,
        ERROR
    }

    /**
     * 消息方向枚举
     */
    public enum MessageDirection {
        INBOUND,
        OUTBOUND
    }

    /**
     * 消息状态枚举
     */
    public enum MessageStatus {
        SENT,
        DELIVERED,
        RECEIVED,
        PROCESSED,
        ERROR,
        TIMEOUT
    }
}