package com.vehicle.communication.protocol;

import com.vehicle.communication.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 协议转换服务
 * 负责在不同车载通信协议之间进行复杂的消息转换
 */
@Service
public class ProtocolConversionService {
    private static final Logger logger = LoggerFactory.getLogger(ProtocolConversionService.class);
    
    // 转换策略映射表
    private final Map<ConversionKey, ProtocolConverter> converters = new ConcurrentHashMap<>();
    
    public ProtocolConversionService() {
        // 初始化各种协议之间的转换策略
        initializeConverters();
    }
    
    /**
     * 初始化协议转换策略
     */
    private void initializeConverters() {
        // DoIP <-> SOME/IP 转换
        registerConverter("DO_IP", "SOME_IP", new DoIpToSomeIpConverter());
        registerConverter("SOME_IP", "DO_IP", new SomeIpToDoIpConverter());
        
        // DoIP <-> DDS 转换
        registerConverter("DO_IP", "DDS", new DoIpToDdsConverter());
        registerConverter("DDS", "DO_IP", new DdsToDoIpConverter());
        
        // DoIP <-> TSN 转换
        registerConverter("DO_IP", "TSN", new DoIpToTsnConverter());
        registerConverter("TSN", "DO_IP", new TsnToDoIpConverter());
        
        // SOME/IP <-> DDS 转换
        registerConverter("SOME_IP", "DDS", new SomeIpToDdsConverter());
        registerConverter("DDS", "SOME_IP", new DdsToSomeIpConverter());
        
        // SOME/IP <-> TSN 转换
        registerConverter("SOME_IP", "TSN", new SomeIpToTsnConverter());
        registerConverter("TSN", "SOME_IP", new TsnToSomeIpConverter());
        
        // DDS <-> TSN 转换
        registerConverter("DDS", "TSN", new DdsToTsnConverter());
        registerConverter("TSN", "DDS", new TsnToDdsConverter());
    }
    
    /**
     * 注册协议转换器
     */
    public void registerConverter(String sourceProtocol, String targetProtocol, ProtocolConverter converter) {
        ConversionKey key = new ConversionKey(sourceProtocol, targetProtocol);
        converters.put(key, converter);
        logger.info("Registered converter from {} to {}", sourceProtocol, targetProtocol);
    }
    
    /**
     * 转换消息协议
     */
    public Message convertProtocol(Message message, String targetProtocol) {
        if (message.getProtocolType().equals(targetProtocol)) {
            // 不需要转换
            return message;
        }
        
        ConversionKey key = new ConversionKey(message.getProtocolType(), targetProtocol);
        ProtocolConverter converter = converters.get(key);
        
        if (converter != null) {
            try {
                logger.debug("Converting message from {} to {}", message.getProtocolType(), targetProtocol);
                return converter.convert(message, targetProtocol);
            } catch (Exception e) {
                logger.error("Error converting message from {} to {}", 
                           message.getProtocolType(), targetProtocol, e);
                // 转换失败时返回原消息，但更新协议类型标记转换失败
                Message failedMessage = new Message(message);
                failedMessage.setProtocolType(targetProtocol);
                failedMessage.setProtocolParam("conversionFailed", true);
                return failedMessage;
            }
        } else {
            // 没有找到直接转换器，尝试使用通用转换
            logger.warn("No direct converter found from {} to {}, using generic conversion", 
                       message.getProtocolType(), targetProtocol);
            return genericConvert(message, targetProtocol);
        }
    }
    
    /**
     * 通用协议转换
     */
    private Message genericConvert(Message message, String targetProtocol) {
        Message converted = new Message(message);
        converted.setProtocolType(targetProtocol);
        
        // 根据目标协议调整一些通用参数
        switch (targetProtocol) {
            case "DO_IP":
                // 为DoIP调整参数
                if (converted.getPayload() == null) {
                    converted.setPayload(new byte[0]);
                }
                // DoIP需要source和target地址
                if (!converted.hasProtocolParam("sourceAddress")) {
                    converted.setProtocolParam("sourceAddress", "192.168.0.100");
                }
                if (!converted.hasProtocolParam("targetAddress")) {
                    converted.setProtocolParam("targetAddress", "192.168.0.200");
                }
                break;
                
            case "TSN":
                // 为TSN调整参数
                if (!converted.hasProtocolParam("streamId")) {
                    // 基于服务ID生成流ID
                    int serviceId = converted.getServiceId();
                    converted.setProtocolParam("streamId", (serviceId << 16) | converted.getInstanceId());
                }
                if (!converted.hasProtocolParam("priority")) {
                    converted.setProtocolParam("priority", 3); // 默认中等优先级
                }
                break;
                
            case "SOME_IP":
                // 为SOME/IP调整参数
                if (!converted.hasProtocolParam("interfaceVersion")) {
                    converted.setProtocolParam("interfaceVersion", 1);
                }
                break;
                
            case "DDS":
                // 为DDS调整参数
                if (!converted.hasProtocolParam("topic")) {
                    // 基于服务和方法生成主题
                    String topic = String.format("%d/%d/%d", 
                                               converted.getServiceId(),
                                               converted.getInstanceId(),
                                               converted.getMethodId());
                    converted.setProtocolParam("topic", topic);
                }
                break;
        }
        
        return converted;
    }
    
    /**
     * 协议转换器接口
     */
    public interface ProtocolConverter {
        Message convert(Message sourceMessage, String targetProtocol);
    }
    
    /**
     * 转换键类
     */
    private static class ConversionKey {
        private final String sourceProtocol;
        private final String targetProtocol;
        
        public ConversionKey(String sourceProtocol, String targetProtocol) {
            this.sourceProtocol = sourceProtocol;
            this.targetProtocol = targetProtocol;
        }
        
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ConversionKey that = (ConversionKey) o;
            return sourceProtocol.equals(that.sourceProtocol) && 
                   targetProtocol.equals(that.targetProtocol);
        }
        
        @Override
        public int hashCode() {
            return 31 * sourceProtocol.hashCode() + targetProtocol.hashCode();
        }
    }
    
    // =================== 具体的协议转换器实现 ===================
    
    /**
     * DoIP到SOME/IP的转换器
     */
    private static class DoIpToSomeIpConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 转换DoIP载荷为SOME/IP格式
            if (source.getPayload() != null) {
                // 提取DoIP中的有效载荷（跳过DoIP头部）
                ByteBuffer buffer = ByteBuffer.wrap(source.getPayload());
                buffer.order(ByteOrder.BIG_ENDIAN);
                
                // 简单示例：将DoIP有效载荷直接作为SOME/IP载荷
                // 实际实现需要根据协议规范进行详细转换
                int payloadType = buffer.getShort() & 0xFFFF;
                int payloadLength = buffer.getInt();
                
                byte[] someIpPayload = new byte[payloadLength];
                if (buffer.remaining() >= payloadLength) {
                    buffer.get(someIpPayload);
                    converted.setPayload(someIpPayload);
                }
            }
            
            // 设置SOME/IP特定参数
            converted.setProtocolParam("interfaceVersion", 1);
            converted.setProtocolParam("messageType", "REQUEST");
            
            return converted;
        }
    }
    
    /**
     * SOME/IP到DoIP的转换器
     */
    private static class SomeIpToDoIpConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 转换SOME/IP载荷为DoIP格式
            if (source.getPayload() != null) {
                // 创建DoIP格式的载荷（添加DoIP头部）
                int payloadLength = source.getPayload().length;
                ByteBuffer buffer = ByteBuffer.allocate(8 + payloadLength); // DoIP头部8字节
                buffer.order(ByteOrder.BIG_ENDIAN);
                
                // DoIP头部字段
                buffer.putShort((short) 0x8001); // 诊断消息类型
                buffer.putInt(payloadLength);
                buffer.putShort((short) 0x00); // 保留字段
                
                // 添加原始载荷
                buffer.put(source.getPayload());
                
                converted.setPayload(buffer.array());
            }
            
            // 设置DoIP特定参数
            converted.setProtocolParam("sourceAddress", "192.168.0.100");
            converted.setProtocolParam("targetAddress", "192.168.0.200");
            converted.setProtocolParam("doIpVersion", 2);
            
            return converted;
        }
    }
    
    /**
     * DoIP到DDS的转换器
     */
    private static class DoIpToDdsConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 设置DDS特定参数
            String topic = String.format("DoIp/%d/%d/%d",
                                       source.getServiceId(),
                                       source.getInstanceId(),
                                       source.getMethodId());
            converted.setProtocolParam("topic", topic);
            converted.setProtocolParam("qos.reliability", "RELIABLE");
            converted.setProtocolParam("qos.durability", "VOLATILE");
            
            return converted;
        }
    }
    
    /**
     * DDS到DoIP的转换器
     */
    private static class DdsToDoIpConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 从DDS主题中提取服务信息
            String topic = source.getProtocolParam("topic", String.class, "");
            if (!topic.isEmpty()) {
                // 解析topic格式：Service/InstanceId/MethodId
                String[] parts = topic.split("/");
                if (parts.length >= 3) {
                    try {
                        converted.setServiceId(Integer.parseInt(parts[0], 16));
                        converted.setInstanceId(Integer.parseInt(parts[1]));
                        converted.setMethodId(Integer.parseInt(parts[2], 16));
                    } catch (NumberFormatException e) {
                        // 忽略解析错误，使用原有值
                    }
                }
            }
            
            // 设置DoIP特定参数
            converted.setProtocolParam("sourceAddress", "192.168.0.100");
            converted.setProtocolParam("targetAddress", "192.168.0.200");
            
            return converted;
        }
    }
    
    /**
     * DoIP到TSN的转换器
     */
    private static class DoIpToTsnConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 设置TSN流参数
            int streamId = (source.getServiceId() << 16) | source.getInstanceId();
            converted.setProtocolParam("streamId", streamId);
            
            // 根据DoIP消息类型设置优先级
            int priority = determinePriorityFromDoIp(source);
            converted.setProtocolParam("priority", priority);
            
            // 设置时间敏感参数
            if (source.getServiceId() >= 0x2000 && source.getServiceId() <= 0x3FFF) {
                converted.setProtocolParam("timeSensitive", true);
                converted.setProtocolParam("deadline", 10000000); // 10ms deadline
            }
            
            return converted;
        }
        
        private int determinePriorityFromDoIp(Message message) {
            // 根据DoIP服务ID确定优先级
            if (message.getServiceId() >= 0x2000 && message.getServiceId() <= 0x2FFF) {
                return 7; // 最高优先级
            } else if (message.getServiceId() >= 0x3000 && message.getServiceId() <= 0x3FFF) {
                return 6;
            } else if (message.getServiceId() >= 0x1000 && message.getServiceId() <= 0x1FFF) {
                return 4;
            }
            return 3; // 默认优先级
        }
    }
    
    /**
     * TSN到DoIP的转换器
     */
    private static class TsnToDoIpConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 设置DoIP特定参数
            converted.setProtocolParam("sourceAddress", "192.168.0.100");
            converted.setProtocolParam("targetAddress", "192.168.0.200");
            
            // 从TSN流ID中提取服务信息
            Integer streamId = source.getProtocolParam("streamId", Integer.class, 0);
            if (streamId != null && streamId > 0) {
                converted.setServiceId(streamId >> 16);
                converted.setInstanceId(streamId & 0xFFFF);
            }
            
            return converted;
        }
    }
    
    /**
     * SOME/IP到DDS的转换器
     */
    private static class SomeIpToDdsConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 设置DDS主题
            String topic = String.format("SomeIp/%d/%d/%d",
                                       source.getServiceId(),
                                       source.getInstanceId(),
                                       source.getMethodId());
            converted.setProtocolParam("topic", topic);
            
            // 根据SOME/IP消息类型设置QoS
            String messageType = source.getProtocolParam("messageType", String.class, "");
            if ("EVENT".equals(messageType) || "NOTIFICATION".equals(messageType)) {
                converted.setProtocolParam("qos.reliability", "BEST_EFFORT");
                converted.setProtocolParam("qos.durability", "TRANSIENT_LOCAL");
            } else {
                converted.setProtocolParam("qos.reliability", "RELIABLE");
                converted.setProtocolParam("qos.durability", "VOLATILE");
            }
            
            return converted;
        }
    }
    
    /**
     * DDS到SOME/IP的转换器
     */
    private static class DdsToSomeIpConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 设置SOME/IP特定参数
            converted.setProtocolParam("interfaceVersion", 1);
            
            // 根据DDS主题确定消息类型
            String topic = source.getProtocolParam("topic", String.class, "");
            if (topic.contains("Event") || topic.contains("Notification")) {
                converted.setProtocolParam("messageType", "EVENT");
            } else {
                converted.setProtocolParam("messageType", "REQUEST");
            }
            
            return converted;
        }
    }
    
    /**
     * SOME/IP到TSN的转换器
     */
    private static class SomeIpToTsnConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 从SOME/IP服务信息生成TSN流ID
            int streamId = (source.getServiceId() << 16) | source.getInstanceId();
            converted.setProtocolParam("streamId", streamId);
            
            // 根据SOME/IP消息类型设置优先级
            String messageType = source.getProtocolParam("messageType", String.class, "");
            Integer priority = determinePriorityFromSomeIp(messageType, source.getServiceId());
            converted.setProtocolParam("priority", priority);
            
            // 设置时间敏感参数
            boolean isEvent = "EVENT".equals(messageType) || "NOTIFICATION".equals(messageType);
            if (isEvent || source.getServiceId() >= 0x3000 && source.getServiceId() <= 0x3FFF) {
                converted.setProtocolParam("timeSensitive", true);
                converted.setProtocolParam("deadline", 5000000); // 5ms deadline
            }
            
            return converted;
        }
        
        private int determinePriorityFromSomeIp(String messageType, int serviceId) {
            if (serviceId >= 0x2000 && serviceId <= 0x2FFF) {
                return 7; // 安全关键服务
            } else if (serviceId >= 0x3000 && serviceId <= 0x3FFF) {
                return 6; // 实时服务
            } else if ("EVENT".equals(messageType)) {
                return 5; // 事件消息
            }
            return 3; // 默认优先级
        }
    }
    
    /**
     * TSN到SOME/IP的转换器
     */
    private static class TsnToSomeIpConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 设置SOME/IP特定参数
            converted.setProtocolParam("interfaceVersion", 1);
            
            // 根据TSN参数确定SOME/IP消息类型
            Boolean timeSensitive = source.getProtocolParam("timeSensitive", Boolean.class, false);
            if (timeSensitive) {
                converted.setProtocolParam("messageType", "EVENT");
            } else {
                converted.setProtocolParam("messageType", "REQUEST");
            }
            
            // 从TSN流ID提取服务信息
            Integer streamId = source.getProtocolParam("streamId", Integer.class, 0);
            if (streamId != null && streamId > 0) {
                converted.setServiceId(streamId >> 16);
                converted.setInstanceId(streamId & 0xFFFF);
            }
            
            return converted;
        }
    }
    
    /**
     * DDS到TSN的转换器
     */
    private static class DdsToTsnConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 生成TSN流ID
            int streamId = (source.getServiceId() << 16) | source.getInstanceId();
            converted.setProtocolParam("streamId", streamId);
            
            // 根据DDS QoS设置TSN参数
            String reliability = source.getProtocolParam("qos.reliability", String.class, "");
            String durability = source.getProtocolParam("qos.durability", String.class, "");
            
            // 设置优先级
            int priority = 3; // 默认优先级
            if ("RELIABLE".equals(reliability)) {
                priority = 5;
            }
            converted.setProtocolParam("priority", priority);
            
            // 对于持久化数据设置较低的时间敏感要求
            if ("VOLATILE".equals(durability)) {
                converted.setProtocolParam("timeSensitive", true);
                converted.setProtocolParam("deadline", 10000000); // 10ms
            }
            
            return converted;
        }
    }
    
    /**
     * TSN到DDS的转换器
     */
    private static class TsnToDdsConverter implements ProtocolConverter {
        @Override
        public Message convert(Message source, String targetProtocol) {
            Message converted = new Message(source);
            converted.setProtocolType(targetProtocol);
            
            // 设置DDS主题
            String topic = String.format("TsnStream/%d", 
                                       source.getProtocolParam("streamId", Integer.class, 0));
            converted.setProtocolParam("topic", topic);
            
            // 根据TSN参数设置DDS QoS
            Boolean timeSensitive = source.getProtocolParam("timeSensitive", Boolean.class, false);
            Integer priority = source.getProtocolParam("priority", Integer.class, 3);
            
            if (timeSensitive && priority >= 6) {
                converted.setProtocolParam("qos.reliability", "RELIABLE");
                converted.setProtocolParam("qos.durability", "VOLATILE");
                converted.setProtocolParam("qos.latencyBudget", 5); // 5ms
            } else {
                converted.setProtocolParam("qos.reliability", "BEST_EFFORT");
                converted.setProtocolParam("qos.durability", "VOLATILE");
            }
            
            return converted;
        }
    }
}