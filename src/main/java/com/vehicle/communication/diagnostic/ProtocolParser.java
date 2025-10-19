package com.vehicle.communication.diagnostic;

import com.vehicle.communication.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * 协议解析器管理类
 */
@Component
public class ProtocolParser {
    private static final Logger logger = LoggerFactory.getLogger(ProtocolParser.class);
    private final Map<String, Function<Message, ParsedMessage>> parsers = new HashMap<>();

    public ProtocolParser() {
        // 注册SOME/IP解析器
        parsers.put("SOME_IP", this::parseSomeIpMessage);
        // 注册DDS解析器
        parsers.put("DDS", this::parseDdsMessage);
    }

    /**
     * 解析消息
     */
    public ParsedMessage parse(Message message) {
        if (message == null) {
            return null;
        }

        String protocolType = message.getProtocolType();
        Function<Message, ParsedMessage> parser = parsers.get(protocolType);
        
        if (parser != null) {
            try {
                return parser.apply(message);
            } catch (Exception e) {
                logger.error("Failed to parse {} message", protocolType, e);
                // 返回基本解析信息
                return createBasicParsedMessage(message);
            }
        } else {
            logger.warn("No parser found for protocol: {}", protocolType);
            return createBasicParsedMessage(message);
        }
    }

    /**
     * 解析SOME/IP消息
     */
    private ParsedMessage parseSomeIpMessage(Message message) {
        SomeIpParsedMessage parsedMessage = new SomeIpParsedMessage(message);
        
        // 解析SOME/IP头部信息
        byte[] payload = message.getPayload();
        if (payload != null && payload.length >= 8) {
            // 解析服务ID、实例ID等
            parsedMessage.setServiceId(message.getServiceId());
            parsedMessage.setInstanceId(message.getInstanceId());
            parsedMessage.setMethodId(message.getMethodId());
            
            // 解析返回码（如果是响应消息）
            if (message.getType() == Message.MessageType.RESPONSE && payload.length >= 16) {
                int returnCode = payload[12] & 0xFF;
                parsedMessage.setReturnCode(returnCode);
                parsedMessage.setReturnCodeDescription(getSomeIpReturnCodeDescription(returnCode));
            }
            
            // 解析负载数据
            parsedMessage.setPayloadData(payload);
        }
        
        return parsedMessage;
    }

    /**
     * 解析DDS消息
     */
    private ParsedMessage parseDdsMessage(Message message) {
        DdsParsedMessage parsedMessage = new DdsParsedMessage(message);
        
        // 基本DDS解析
        parsedMessage.setTopicName("Unknown"); // 需要根据实际DDS协议规范实现
        parsedMessage.setSampleCount(1);
        
        return parsedMessage;
    }

    /**
     * 创建基本的解析消息
     */
    private ParsedMessage createBasicParsedMessage(Message message) {
        BasicParsedMessage parsedMessage = new BasicParsedMessage(message);
        parsedMessage.setSummary(String.format("%s message from %s to %s", 
                message.getType(), message.getSource(), message.getDestination()));
        return parsedMessage;
    }

    /**
     * 获取SOME/IP返回码描述
     */
    private String getSomeIpReturnCodeDescription(int returnCode) {
        switch (returnCode) {
            case 0x00: return "E_OK";               
            case 0x01: return "E_NOT_OK";          
            case 0x02: return "E_UNKNOWN_SERVICE"; 
            case 0x03: return "E_UNKNOWN_METHOD";  
            case 0x04: return "E_NOT_READY";       
            case 0x05: return "E_NOT_REACHABLE";   
            case 0x06: return "E_TIMEOUT";         
            case 0x07: return "E_WRONG_PROTOCOL_VERSION"; 
            case 0x08: return "E_WRONG_INTERFACE_VERSION"; 
            case 0x09: return "E_MALFORMED_MESSAGE"; 
            case 0x0A: return "E_WRONG_MESSAGE_TYPE"; 
            default: return "Unknown return code: 0x" + Integer.toHexString(returnCode);
        }
    }

    /**
     * 注册自定义解析器
     */
    public void registerParser(String protocolType, Function<Message, ParsedMessage> parser) {
        parsers.put(protocolType, parser);
        logger.info("Registered custom parser for protocol: {}", protocolType);
    }

    /**
     * 解析消息的基础类
     */
    public static abstract class ParsedMessage {
        protected final Message originalMessage;
        protected String summary;
        protected Map<String, Object> fields = new HashMap<>();

        public ParsedMessage(Message message) {
            this.originalMessage = message;
        }

        public Message getOriginalMessage() {
            return originalMessage;
        }

        public String getSummary() {
            return summary;
        }

        public void setSummary(String summary) {
            this.summary = summary;
        }

        public Map<String, Object> getFields() {
            return fields;
        }

        public void addField(String key, Object value) {
            fields.put(key, value);
        }

        @Override
        public String toString() {
            return summary;
        }
    }

    /**
     * 基本解析消息类
     */
    public static class BasicParsedMessage extends ParsedMessage {
        public BasicParsedMessage(Message message) {
            super(message);
        }
    }

    /**
     * SOME/IP解析消息类
     */
    public static class SomeIpParsedMessage extends ParsedMessage {
        private long serviceId;
        private long instanceId;
        private long methodId;
        private int returnCode;
        private String returnCodeDescription;
        private byte[] payloadData;

        public SomeIpParsedMessage(Message message) {
            super(message);
        }

        // Getters and Setters
        public long getServiceId() {
            return serviceId;
        }

        public void setServiceId(long serviceId) {
            this.serviceId = serviceId;
            addField("ServiceId", "0x" + Long.toHexString(serviceId));
        }

        public long getInstanceId() {
            return instanceId;
        }

        public void setInstanceId(long instanceId) {
            this.instanceId = instanceId;
            addField("InstanceId", "0x" + Long.toHexString(instanceId));
        }

        public long getMethodId() {
            return methodId;
        }

        public void setMethodId(long methodId) {
            this.methodId = methodId;
            addField("MethodId", "0x" + Long.toHexString(methodId));
        }

        public int getReturnCode() {
            return returnCode;
        }

        public void setReturnCode(int returnCode) {
            this.returnCode = returnCode;
            addField("ReturnCode", "0x" + Integer.toHexString(returnCode));
        }

        public String getReturnCodeDescription() {
            return returnCodeDescription;
        }

        public void setReturnCodeDescription(String returnCodeDescription) {
            this.returnCodeDescription = returnCodeDescription;
            addField("ReturnCodeDescription", returnCodeDescription);
        }

        public byte[] getPayloadData() {
            return payloadData;
        }

        public void setPayloadData(byte[] payloadData) {
            this.payloadData = payloadData;
            addField("PayloadSize", payloadData.length);
            // 可以添加更多的负载解析逻辑
        }
    }

    /**
     * DDS解析消息类
     */
    public static class DdsParsedMessage extends ParsedMessage {
        private String topicName;
        private int sampleCount;

        public DdsParsedMessage(Message message) {
            super(message);
        }

        // Getters and Setters
        public String getTopicName() {
            return topicName;
        }

        public void setTopicName(String topicName) {
            this.topicName = topicName;
            addField("TopicName", topicName);
        }

        public int getSampleCount() {
            return sampleCount;
        }

        public void setSampleCount(int sampleCount) {
            this.sampleCount = sampleCount;
            addField("SampleCount", sampleCount);
        }
    }
}