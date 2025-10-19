package com.vehicle.communication.message.serialization;

import com.vehicle.communication.message.Message;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteOrder;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * TSN消息序列化器，使用TSN协议原生格式进行序列化和反序列化
 */
public class TsnMessageSerializer {
    private static final Logger logger = LoggerFactory.getLogger(TsnMessageSerializer.class);
    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_DATE_TIME;
    private static final int HEADER_LENGTH = 42; // TSN扩展以太网头部长度
    
    /**
     * 序列化消息为TSN协议格式的字节数组
     */
    public byte[] serialize(Message message) {
        try {
            // 创建ByteBuf，使用网络字节序（大端序）
            ByteBuf buffer = Unpooled.buffer(HEADER_LENGTH + 1024); // 预留足够空间
            buffer.order(ByteOrder.BIG_ENDIAN);
            
            // 1. 写入TSN扩展以太网头部
            writeTsnHeader(buffer, message);
            
            // 2. 写入应用层数据
            writePayload(buffer, message);
            
            // 3. 转换为字节数组
            byte[] result = new byte[buffer.readableBytes()];
            buffer.readBytes(result);
            buffer.release();
            
            return result;
        } catch (Exception e) {
            logger.error("Failed to serialize TSN message", e);
            throw new RuntimeException("Failed to serialize TSN message", e);
        }
    }
    
    /**
     * 从TSN协议格式的字节数组反序列化消息
     */
    public Message deserialize(byte[] data) {
        try {
            // 创建ByteBuf，使用网络字节序（大端序）
            ByteBuf buffer = Unpooled.wrappedBuffer(data);
            buffer.order(ByteOrder.BIG_ENDIAN);
            
            Message message = new Message();
            message.setProtocolType("TSN");
            
            // 1. 读取TSN扩展以太网头部
            readTsnHeader(buffer, message);
            
            // 2. 读取应用层数据
            readPayload(buffer, message);
            
            buffer.release();
            return message;
        } catch (Exception e) {
            logger.error("Failed to deserialize TSN message", e);
            throw new RuntimeException("Failed to deserialize TSN message", e);
        }
    }
    
    /**
     * 写入TSN扩展以太网头部
     */
    private void writeTsnHeader(ByteBuf buffer, Message message) {
        // 流标识（Stream ID）
        String streamId = (String) message.getProtocolParam("streamId");
        if (streamId != null && streamId.length() <= 8) {
            buffer.writeBytes(streamId.getBytes(), 0, Math.min(streamId.length(), 8));
            buffer.writeZero(8 - Math.min(streamId.length(), 8)); // 填充到8字节
        } else {
            buffer.writeZero(8);
        }
        
        // 优先级（Priority）- 3位
        int priority = (int) message.getProtocolParam("priority", Integer.class, 7);
        buffer.writeByte((priority & 0x7) << 5); // 优先级占高3位
        
        // 时间敏感标志 - 1位
        buffer.writeByte(buffer.readByte() | 0x10); // 设置时间敏感标志
        
        // 保留位 - 4位
        buffer.writeByte(buffer.readByte() & 0xF0); // 确保低4位为0
        
        // 截止时间（Deadline）- 32位，单位微秒
        long deadline = (long) message.getProtocolParam("deadline", Long.class, 0L);
        buffer.writeInt((int) deadline);
        
        // 时间戳（Timestamp）- 64位，纳秒级
        long timestampNanos = System.nanoTime();
        buffer.writeLong(timestampNanos);
        
        // 帧序列号（Frame Sequence Number）- 32位
        int sequenceNumber = (int) message.getProtocolParam("sequenceNumber", Integer.class, 0);
        buffer.writeInt(sequenceNumber);
        
        // 带宽预留标识（Bandwidth Reservation ID）- 16位
        int bandwidthId = (int) message.getProtocolParam("bandwidthId", Integer.class, 0);
        buffer.writeShort(bandwidthId);
        
        // 保留字段
        buffer.writeZero(4);
    }
    
    /**
     * 读取TSN扩展以太网头部
     */
    private void readTsnHeader(ByteBuf buffer, Message message) {
        // 读取流标识
        byte[] streamIdBytes = new byte[8];
        buffer.readBytes(streamIdBytes);
        String streamId = new String(streamIdBytes).trim();
        message.setProtocolParam("streamId", streamId);
        
        // 读取优先级和标志
        byte priorityByte = buffer.readByte();
        int priority = (priorityByte >> 5) & 0x7;
        boolean timeSensitive = (priorityByte & 0x10) != 0;
        
        message.setProtocolParam("priority", priority);
        message.setProtocolParam("timeSensitive", timeSensitive);
        
        // 跳过保留位
        buffer.skipBytes(1);
        
        // 读取截止时间
        long deadline = buffer.readUnsignedInt();
        message.setProtocolParam("deadline", deadline);
        
        // 读取时间戳
        long timestampNanos = buffer.readLong();
        message.setProtocolParam("timestampNanos", timestampNanos);
        
        // 读取帧序列号
        int sequenceNumber = buffer.readInt();
        message.setProtocolParam("sequenceNumber", sequenceNumber);
        
        // 读取带宽预留标识
        int bandwidthId = buffer.readShort();
        message.setProtocolParam("bandwidthId", bandwidthId);
        
        // 跳过保留字段
        buffer.skipBytes(4);
    }
    
    /**
     * 写入应用层数据
     */
    private void writePayload(ByteBuf buffer, Message message) {
        // 写入消息ID
        buffer.writeLong(message.getMessageId());
        
        // 写入时间戳
        String timestamp = message.getTimestamp() != null ? 
                message.getTimestamp().format(ISO_FORMATTER) : 
                LocalDateTime.now().format(ISO_FORMATTER);
        buffer.writeInt(timestamp.length());
        buffer.writeBytes(timestamp.getBytes());
        
        // 写入源地址和目标地址
        String source = message.getSource() != null ? message.getSource() : "";
        buffer.writeInt(source.length());
        buffer.writeBytes(source.getBytes());
        
        String destination = message.getDestination() != null ? message.getDestination() : "";
        buffer.writeInt(destination.length());
        buffer.writeBytes(destination.getBytes());
        
        // 写入服务ID、实例ID和方法ID
        buffer.writeLong(message.getServiceId());
        buffer.writeInt(message.getInstanceId());
        buffer.writeInt(message.getMethodId());
        
        // 写入载荷数据
        byte[] payload = message.getPayload();
        if (payload != null) {
            buffer.writeInt(payload.length);
            buffer.writeBytes(payload);
        } else {
            buffer.writeInt(0);
        }
        
        // 写入消息类型
        buffer.writeInt(message.getType() != null ? message.getType().ordinal() : 0);
        
        // 写入关联ID（如适用）
        String correlationId = message.getCorrelationId() != null ? message.getCorrelationId() : "";
        buffer.writeInt(correlationId.length());
        buffer.writeBytes(correlationId.getBytes());
        
        // 写入TSN特有参数
        if (message.getTopic() != null) {
            buffer.writeInt(message.getTopic().length());
            buffer.writeBytes(message.getTopic().getBytes());
        } else {
            buffer.writeInt(0);
        }
    }
    
    /**
     * 读取应用层数据
     */
    private void readPayload(ByteBuf buffer, Message message) {
        // 读取消息ID
        message.setMessageId(buffer.readLong());
        
        // 读取时间戳
        int timestampLength = buffer.readInt();
        byte[] timestampBytes = new byte[timestampLength];
        buffer.readBytes(timestampBytes);
        String timestampStr = new String(timestampBytes);
        try {
            message.setTimestamp(LocalDateTime.parse(timestampStr, ISO_FORMATTER));
        } catch (Exception e) {
            message.setTimestamp(LocalDateTime.now());
        }
        
        // 读取源地址
        int sourceLength = buffer.readInt();
        byte[] sourceBytes = new byte[sourceLength];
        buffer.readBytes(sourceBytes);
        message.setSource(new String(sourceBytes));
        
        // 读取目标地址
        int destLength = buffer.readInt();
        byte[] destBytes = new byte[destLength];
        buffer.readBytes(destBytes);
        message.setDestination(new String(destBytes));
        
        // 读取服务ID、实例ID和方法ID
        message.setServiceId(buffer.readLong());
        message.setInstanceId(buffer.readInt());
        message.setMethodId(buffer.readInt());
        
        // 读取载荷数据
        int payloadLength = buffer.readInt();
        if (payloadLength > 0) {
            byte[] payload = new byte[payloadLength];
            buffer.readBytes(payload);
            message.setPayload(payload);
        }
        
        // 读取消息类型
        int typeOrdinal = buffer.readInt();
        if (typeOrdinal >= 0 && typeOrdinal < Message.MessageType.values().length) {
            message.setType(Message.MessageType.values()[typeOrdinal]);
        }
        
        // 读取关联ID
        int correlationLength = buffer.readInt();
        if (correlationLength > 0) {
            byte[] correlationBytes = new byte[correlationLength];
            buffer.readBytes(correlationBytes);
            message.setCorrelationId(new String(correlationBytes));
        }
        
        // 读取TSN特有参数
        int topicLength = buffer.readInt();
        if (topicLength > 0) {
            byte[] topicBytes = new byte[topicLength];
            buffer.readBytes(topicBytes);
            message.setTopic(new String(topicBytes));
        }
    }
}