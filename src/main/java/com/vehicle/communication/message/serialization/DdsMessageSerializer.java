package com.vehicle.communication.message.serialization;

import com.vehicle.communication.message.Message;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * DDS协议消息序列化工具类
 * 使用DDS原生格式进行序列化和反序列化
 */
@Component
public class DdsMessageSerializer {

    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_DATE_TIME;
    private static final int HEADER_SIZE = 128; // 预估的头部大小

    /**
     * 将Message对象序列化为DDS格式的字节数组
     */
    public byte[] serialize(Message message) {
        if (message == null) {
            return null;
        }

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             DataOutputStream dos = new DataOutputStream(baos)) {

            // 写入DDS消息头部信息
            writeHeader(dos, message);

            // 写入消息主体内容
            writeMessageBody(dos, message);

            return baos.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Failed to serialize DDS message", e);
        }
    }

    /**
     * 从DDS格式的字节数组反序列化为Message对象
     */
    public Message deserialize(byte[] data) {
        if (data == null || data.length == 0) {
            return null;
        }

        try (ByteArrayInputStream bais = new ByteArrayInputStream(data);
             DataInputStream dis = new DataInputStream(bais)) {

            Message message = new Message();

            // 读取DDS消息头部信息
            readHeader(dis, message);

            // 读取消息主体内容
            readMessageBody(dis, message);

            return message;
        } catch (IOException e) {
            throw new RuntimeException("Failed to deserialize DDS message", e);
        }
    }

    /**
     * 写入DDS消息头部
     */
    private void writeHeader(DataOutputStream dos, Message message) throws IOException {
        // 在真实的DDS实现中，这里会写入DDS协议特定的头部信息
        // 例如：主题信息、QoS设置等
        
        // 写入协议标识符
        dos.writeUTF("DDS");
        // 写入版本信息
        dos.writeShort(1);
        dos.writeShort(0);
        // 写入时间戳
        dos.writeUTF(message.getTimestamp().format(ISO_FORMATTER));
        // 预留字节
        dos.write(new byte[64]);
    }

    /**
     * 读取DDS消息头部
     */
    private void readHeader(DataInputStream dis, Message message) throws IOException {
        // 读取协议标识符
        String protocol = dis.readUTF();
        // 读取版本信息
        short majorVersion = dis.readShort();
        short minorVersion = dis.readShort();
        // 读取时间戳
        String timestampStr = dis.readUTF();
        try {
            message.setTimestamp(LocalDateTime.parse(timestampStr, ISO_FORMATTER));
        } catch (Exception e) {
            message.setTimestamp(LocalDateTime.now());
        }
        // 跳过预留字节
        dis.skipBytes(64);
    }

    /**
     * 写入消息主体内容
     */
    private void writeMessageBody(DataOutputStream dos, Message message) throws IOException {
        // 写入消息ID
        dos.writeUTF(message.getMessageId() != null ? message.getMessageId() : UUID.randomUUID().toString());
        
        // 写入协议类型
        dos.writeUTF(message.getProtocolType() != null ? message.getProtocolType() : "DDS");
        
        // 写入服务ID、实例ID、方法ID
        dos.writeLong(message.getServiceId());
        dos.writeLong(message.getInstanceId());
        dos.writeLong(message.getMethodId());
        
        // 写入消息类型
        if (message.getType() != null) {
            dos.writeUTF(message.getType().name());
        } else {
            dos.writeUTF("REQUEST");
        }
        
        // 写入消息方向
        if (message.getDirection() != null) {
            dos.writeUTF(message.getDirection().name());
        } else {
            dos.writeUTF("OUTBOUND");
        }
        
        // 写入消息状态
        if (message.getStatus() != null) {
            dos.writeUTF(message.getStatus().name());
        } else {
            dos.writeUTF("SENT");
        }
        
        // 写入源和目的地
        dos.writeUTF(message.getSource() != null ? message.getSource() : "");
        dos.writeUTF(message.getDestination() != null ? message.getDestination() : "");
        
        // 写入关联ID
        dos.writeLong(message.getCorrelationId());
        
        // 写入负载数据
        if (message.getPayload() != null) {
            dos.writeInt(message.getPayload().length);
            dos.write(message.getPayload());
        } else {
            dos.writeInt(0);
        }
    }

    /**
     * 读取消息主体内容
     */
    private void readMessageBody(DataInputStream dis, Message message) throws IOException {
        // 读取消息ID
        message.setMessageId(dis.readUTF());
        
        // 读取协议类型
        message.setProtocolType(dis.readUTF());
        
        // 读取服务ID、实例ID、方法ID
        message.setServiceId(dis.readLong());
        message.setInstanceId(dis.readLong());
        message.setMethodId(dis.readLong());
        
        // 读取消息类型
        try {
            message.setType(Message.MessageType.valueOf(dis.readUTF()));
        } catch (Exception e) {
            message.setType(Message.MessageType.REQUEST);
        }
        
        // 读取消息方向
        try {
            message.setDirection(Message.MessageDirection.valueOf(dis.readUTF()));
        } catch (Exception e) {
            message.setDirection(Message.MessageDirection.INBOUND);
        }
        
        // 读取消息状态
        try {
            message.setStatus(Message.MessageStatus.valueOf(dis.readUTF()));
        } catch (Exception e) {
            message.setStatus(Message.MessageStatus.RECEIVED);
        }
        
        // 读取源和目的地
        message.setSource(dis.readUTF());
        message.setDestination(dis.readUTF());
        
        // 读取关联ID
        message.setCorrelationId(dis.readLong());
        
        // 读取负载数据
        int payloadLength = dis.readInt();
        if (payloadLength > 0) {
            byte[] payload = new byte[payloadLength];
            dis.readFully(payload);
            message.setPayload(payload);
        }
    }
}