package com.vehicle.communication.message.serialization;

import com.vehicle.communication.message.Message;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * SOME/IP协议消息序列化工具类
 * 使用SOME/IP原生格式进行序列化和反序列化
 */
@Component
public class SomeIpMessageSerializer {

    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_DATE_TIME;
    public static final int SOMEIP_HEADER_SIZE = 16; // SOME/IP标准头部大小

    /**
     * 将Message对象序列化为SOME/IP格式的ByteBuf
     */
    public ByteBuf serialize(Message message, int serviceId, int instanceId, int methodId) {
        if (message == null) {
            return null;
        }

        // 创建ByteBuf，预分配足够的空间
        ByteBuf buffer = Unpooled.buffer(SOMEIP_HEADER_SIZE + estimateMessageSize(message));

        // 写入SOME/IP标准头部
        writeSomeIpHeader(buffer, serviceId, instanceId, methodId, message);

        // 写入应用层负载（自定义消息格式）
        writeApplicationPayload(buffer, message);

        return buffer;
    }

    /**
     * 从SOME/IP格式的ByteBuf反序列化为Message对象
     */
    public Message deserialize(ByteBuf buffer) {
        if (buffer == null || buffer.readableBytes() < SOMEIP_HEADER_SIZE) {
            return null;
        }

        Message message = new Message();

        // 读取SOME/IP头部信息
        int serviceId = buffer.readInt();
        short instanceId = buffer.readShort();
        short methodId = buffer.readShort();
        int length = buffer.readInt();
        short majorVersion = buffer.readShort();
        short minorVersion = buffer.readShort();
        int requestId = buffer.readInt();
        int protocolVersion = buffer.readInt();

        // 设置消息基本信息
        message.setServiceId(serviceId);
        message.setInstanceId(instanceId);
        message.setMethodId(methodId);
        message.setCorrelationId(requestId);
        message.setProtocolType("SOME_IP");

        // 读取应用层负载
        if (buffer.readableBytes() > 0) {
            readApplicationPayload(buffer, message);
        }

        return message;
    }

    /**
     * 写入SOME/IP标准头部
     */
    private void writeSomeIpHeader(ByteBuf buffer, int serviceId, int instanceId, int methodId, Message message) {
        // Service ID (4 bytes)
        buffer.writeInt(serviceId);
        
        // Instance ID (2 bytes)
        buffer.writeShort(instanceId);
        
        // Method ID (2 bytes)
        buffer.writeShort(methodId);
        
        // Length (4 bytes) - 先留空，后续计算后更新
        int lengthPos = buffer.writerIndex();
        buffer.writeInt(0);
        
        // Major Version (1 byte) + Minor Version (1 byte)
        buffer.writeShort(0x0100); // 默认版本 1.0
        
        // Request ID (4 bytes) - 使用消息的correlationId
        buffer.writeInt((int) message.getCorrelationId());
        
        // Protocol Version (4 bytes)
        buffer.writeInt(0x01); // SOME/IP v1
        
        // 计算并更新长度字段
        int payloadLength = buffer.writerIndex() - SOMEIP_HEADER_SIZE;
        buffer.setInt(lengthPos, payloadLength);
    }

    /**
     * 写入应用层负载
     */
    private void writeApplicationPayload(ByteBuf buffer, Message message) {
        // 写入消息ID
        String messageId = message.getMessageId() != null ? message.getMessageId() : UUID.randomUUID().toString();
        writeString(buffer, messageId);
        
        // 写入时间戳
        writeString(buffer, message.getTimestamp().format(ISO_FORMATTER));
        
        // 写入消息类型
        if (message.getType() != null) {
            buffer.writeByte(message.getType().ordinal());
        } else {
            buffer.writeByte(0); // 默认REQUEST
        }
        
        // 写入消息方向
        if (message.getDirection() != null) {
            buffer.writeByte(message.getDirection().ordinal());
        } else {
            buffer.writeByte(1); // 默认OUTBOUND
        }
        
        // 写入消息状态
        if (message.getStatus() != null) {
            buffer.writeByte(message.getStatus().ordinal());
        } else {
            buffer.writeByte(0); // 默认SENT
        }
        
        // 写入源和目的地
        writeString(buffer, message.getSource() != null ? message.getSource() : "");
        writeString(buffer, message.getDestination() != null ? message.getDestination() : "");
        
        // 写入负载数据
        if (message.getPayload() != null) {
            buffer.writeInt(message.getPayload().length);
            buffer.writeBytes(message.getPayload());
        } else {
            buffer.writeInt(0);
        }
    }

    /**
     * 读取应用层负载
     */
    private void readApplicationPayload(ByteBuf buffer, Message message) {
        // 读取消息ID
        message.setMessageId(readString(buffer));
        
        // 读取时间戳
        try {
            String timestampStr = readString(buffer);
            message.setTimestamp(LocalDateTime.parse(timestampStr, ISO_FORMATTER));
        } catch (Exception e) {
            message.setTimestamp(LocalDateTime.now());
        }
        
        // 读取消息类型
        try {
            int typeOrdinal = buffer.readByte();
            if (typeOrdinal >= 0 && typeOrdinal < Message.MessageType.values().length) {
                message.setType(Message.MessageType.values()[typeOrdinal]);
            }
        } catch (Exception e) {
            message.setType(Message.MessageType.REQUEST);
        }
        
        // 读取消息方向
        try {
            int dirOrdinal = buffer.readByte();
            if (dirOrdinal >= 0 && dirOrdinal < Message.MessageDirection.values().length) {
                message.setDirection(Message.MessageDirection.values()[dirOrdinal]);
            }
        } catch (Exception e) {
            message.setDirection(Message.MessageDirection.INBOUND);
        }
        
        // 读取消息状态
        try {
            int statusOrdinal = buffer.readByte();
            if (statusOrdinal >= 0 && statusOrdinal < Message.MessageStatus.values().length) {
                message.setStatus(Message.MessageStatus.values()[statusOrdinal]);
            }
        } catch (Exception e) {
            message.setStatus(Message.MessageStatus.RECEIVED);
        }
        
        // 读取源和目的地
        message.setSource(readString(buffer));
        message.setDestination(readString(buffer));
        
        // 读取负载数据
        int payloadLength = buffer.readInt();
        if (payloadLength > 0 && buffer.readableBytes() >= payloadLength) {
            byte[] payload = new byte[payloadLength];
            buffer.readBytes(payload);
            message.setPayload(payload);
        }
    }

    /**
     * 写入字符串到ByteBuf（先写入长度，再写入内容）
     */
    private void writeString(ByteBuf buffer, String str) {
        byte[] bytes = str.getBytes(StandardCharsets.UTF_8);
        buffer.writeShort(bytes.length);
        buffer.writeBytes(bytes);
    }

    /**
     * 从ByteBuf读取字符串（先读取长度，再读取内容）
     */
    private String readString(ByteBuf buffer) {
        short length = buffer.readShort();
        if (length > 0 && buffer.readableBytes() >= length) {
            byte[] bytes = new byte[length];
            buffer.readBytes(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return "";
    }

    /**
     * 估计消息大小，用于预分配缓冲区
     */
    private int estimateMessageSize(Message message) {
        int size = 0;
        // 消息ID
        size += 2 + (message.getMessageId() != null ? message.getMessageId().length() : 36);
        // 时间戳
        size += 2 + 30; // ISO格式时间戳大约30字节
        // 类型、方向、状态
        size += 3;
        // 源和目的地
        size += 2 + (message.getSource() != null ? message.getSource().length() : 0);
        size += 2 + (message.getDestination() != null ? message.getDestination().length() : 0);
        // 负载
        size += 4 + (message.getPayload() != null ? message.getPayload().length : 0);
        return size;
    }

    /**
     * 直接序列化Message为字节数组（不包含SOME/IP头部）
     * 用于某些特殊场景
     */
    public byte[] serializeToBytes(Message message) {
        ByteBuf buffer = serialize(message, (int) message.getServiceId(), (int) message.getInstanceId(), (int) message.getMethodId());
        if (buffer != null) {
            try {
                byte[] bytes = new byte[buffer.readableBytes()];
                buffer.readBytes(bytes);
                return bytes;
            } finally {
                buffer.release();
            }
        }
        return null;
    }
}