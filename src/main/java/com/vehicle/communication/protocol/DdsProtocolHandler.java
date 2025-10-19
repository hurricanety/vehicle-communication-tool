package com.vehicle.communication.protocol;

import com.vehicle.communication.config.CommunicationConfig;
import com.vehicle.communication.message.Message;
import com.vehicle.communication.message.serialization.DdsMessageSerializer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DDS协议处理器实现
 */
@Component("dds")
@Slf4j
public class DdsProtocolHandler implements ProtocolHandler {

    private static final String PROTOCOL_TYPE = "DDS";
    private CommunicationConfig config;
    private final List<MessageListener> listeners = new ArrayList<>();
    private final Map<String, CompletableFuture<Message>> pendingResponses = new ConcurrentHashMap<>();
    private boolean connected = false;
    private Object participant; // DDS参与者
    private Object publisher; // DDS发布者
    private Object subscriber; // DDS订阅者
    private Map<String, Object> writers = new ConcurrentHashMap<>(); // DDS数据写入器
    private Map<String, Object> readers = new ConcurrentHashMap<>(); // DDS数据读取器
    
    @Autowired
    private DdsMessageSerializer messageSerializer;

    @Override
    public void initialize(CommunicationConfig config) {
        this.config = config;
        log.info("Initializing DDS protocol handler with config: {}", config.getName());
    }

    @Override
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        
        try {
            if (!isConnected()) {
                log.error("DDS not connected, cannot send message");
                future.completeExceptionally(new IllegalStateException("DDS not connected"));
                return future;
            }

            String topic = config.getProtocolParam("topic");
            if (topic == null || topic.isEmpty()) {
                log.error("No topic specified in DDS config");
                future.completeExceptionally(new IllegalArgumentException("No topic specified"));
                return future;
            }

            // 获取或创建数据写入器
            Object writer = writers.computeIfAbsent(topic, this::createDataWriter);
            if (writer != null) {
                // 使用DDS专用序列化器序列化消息
            byte[] serializedMessage = messageSerializer.serialize(message);
                
                // 转换消息并发布
                publishData(writer, message, serializedMessage);
                log.debug("DDS message published to topic {}: {}, message size: {}", 
                          topic, message.getMessageId(), serializedMessage.length);
                
                // DDS是发布/订阅模式，这里简化处理，立即完成future
                // 实际应用中可能需要等待确认或不使用future模式
                future.complete(message);
            } else {
                future.completeExceptionally(new IllegalStateException("Failed to create data writer"));
            }
        } catch (Exception e) {
            log.error("Error sending DDS message", e);
            future.completeExceptionally(e);
        }

        return future;
    }

    @Override
    public void receiveMessage(Message message) {
        // 处理接收到的消息
        String messageId = message.getMessageId();
        CompletableFuture<Message> future = pendingResponses.remove(messageId);
        if (future != null) {
            future.complete(message);
        }

        // 通知所有监听器
        for (MessageListener listener : listeners) {
            try {
                listener.onMessageReceived(message);
            } catch (Exception e) {
                log.error("Error in message listener", e);
            }
        }
    }

    @Override
    public void registerMessageListener(MessageListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
            log.info("Registered message listener: {}", listener.getClass().getSimpleName());
        }
    }

    @Override
    public void start() {
        if (connected) {
            log.warn("DDS handler already started");
            return;
        }

        try {
            // 初始化DDS参与者
            initializeDdsParticipant();
            connected = true;
            log.info("DDS protocol handler started with domain ID: {}", 
                     config.getProtocolParam("domainId", Integer.class, 0));
            
            // 启动数据读取线程
            startDataReading();
        } catch (Exception e) {
            log.error("Failed to start DDS protocol handler", e);
            connected = false;
        }
    }

    @Override
    public void stop() {
        try {
            // 清理DDS资源
            cleanupDdsResources();
            connected = false;
            pendingResponses.clear();
            listeners.clear();
            writers.clear();
            readers.clear();
            log.info("DDS protocol handler stopped");
        } catch (Exception e) {
            log.error("Error stopping DDS protocol handler", e);
        }
    }

    @Override
    public String getProtocolType() {
        return PROTOCOL_TYPE;
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    /**
     * 初始化DDS参与者
     */
    private void initializeDdsParticipant() {
        // 实际实现应使用DDS库如Fast DDS、OpenDDS等
        // 这里简化处理
        int domainId = config.getProtocolParam("domainId", Integer.class, 0);
        String participantName = config.getProtocolParam("participantName", String.class, "VehicleCommunicationTool");
        
        log.info("Creating DDS participant with domainId={}, name={}", domainId, participantName);
        
        // 模拟创建DDS参与者
        participant = new Object();
        publisher = new Object();
        subscriber = new Object();
    }

    /**
     * 创建数据写入器
     */
    private Object createDataWriter(String topic) {
        // 实际实现应使用DDS库
        log.info("Creating DDS data writer for topic: {}", topic);
        return new Object(); // 模拟返回数据写入器
    }

    /**
     * 发布数据
     */
    private void publishData(Object writer, Message message, byte[] serializedMessage) {
        // 实际实现应使用DDS库将序列化后的消息发布到DDS网络
        log.debug("Publishing serialized data to DDS");
    }
    
    /**
     * 处理接收到的数据
     */
    private void processReceivedData(byte[] data, String topicName) {
        try {
            // 使用DDS专用序列化器反序列化消息
            Message message = messageSerializer.deserialize(data);
            if (message != null) {
                message.setTopic(topicName);
                message.setProtocolType(getProtocolType());
                
                // 解析topicName获取serviceId, instanceId, methodId
                String[] parts = topicName.split("\\.");
                if (parts.length >= 3) {
                    try {
                        message.setServiceId(Long.parseLong(parts[0]));
                        message.setInstanceId(Integer.parseInt(parts[1]));
                        message.setMethodId(Integer.parseInt(parts[2]));
                    } catch (NumberFormatException e) {
                        log.warn("Failed to parse topicName for message IDs", e);
                    }
                }
                
                // 调用receiveMessage方法处理消息
                receiveMessage(message);
            }
        } catch (Exception e) {
            log.warn("Failed to process received DDS data", e);
        }
    }

    /**
     * 启动数据读取
     */
    private void startDataReading() {
        // 实际实现应启动线程监听DDS数据
        log.info("Starting DDS data reading");
        
        // 简化实现，实际应用中应使用DDS库的监听机制
        String topic = config.getProtocolParam("topic");
        if (topic != null) {
            Object reader = createDataReader(topic);
            if (reader != null) {
                readers.put(topic, reader);
            }
        }
    }

    /**
     * 创建数据读取器
     */
    private Object createDataReader(String topic) {
        // 实际实现应使用DDS库
        log.info("Creating DDS data reader for topic: {}", topic);
        return new Object(); // 模拟返回数据读取器
    }

    /**
     * 清理DDS资源
     */
    private void cleanupDdsResources() {
        // 实际实现应释放DDS资源
        log.info("Cleaning up DDS resources");
        participant = null;
        publisher = null;
        subscriber = null;
    }

    /**
     * 获取协议参数，如果不存在则返回默认值
     */
    private <T> T getProtocolParam(String key, Class<T> type, T defaultValue) {
        Map<String, Object> params = config.getProtocolParams();
        if (params != null && params.containsKey(key)) {
            Object value = params.get(key);
            if (type.isInstance(value)) {
                return type.cast(value);
            }
        }
        return defaultValue;
    }
}