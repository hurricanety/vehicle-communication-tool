package com.vehicle.communication.message.serialization;

import com.vehicle.communication.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * DoIP消息序列化器，使用DoIP协议原生格式进行序列化和反序列化
 */
public class DoIpMessageSerializer {
    private static final Logger logger = LoggerFactory.getLogger(DoIpMessageSerializer.class);
    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_DATE_TIME;
    private static final int HEADER_LENGTH = 8; // DoIP头部长度：版本(2) + 逆版本(2) + 载荷类型(2) + 载荷长度(2)
    private static final short PROTOCOL_VERSION = 0x02; // DoIP ISO 13400:2019版本
    
    /**
     * 序列化消息为DoIP协议格式的字节数组
     */
    public byte[] serialize(Message message) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             DataOutputStream dos = new DataOutputStream(baos)) {
            
            // 1. 写入DoIP头部
            writeHeader(dos, message);
            
            // 2. 写入应用层数据
            writePayload(dos, message);
            
            return baos.toByteArray();
        } catch (IOException e) {
            logger.error("Failed to serialize DoIP message", e);
            throw new RuntimeException("Failed to serialize DoIP message", e);
        }
    }
    
    /**
     * 从DoIP协议格式的字节数组反序列化消息
     */
    public Message deserialize(byte[] data) {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(data);
             DataInputStream dis = new DataInputStream(bais)) {
            
            Message message = new Message();
            message.setProtocolType("DO_IP");
            
            // 1. 读取DoIP头部
            readHeader(dis, message);
            
            // 2. 读取应用层数据
            readPayload(dis, message);
            
            return message;
        } catch (IOException e) {
            logger.error("Failed to deserialize DoIP message", e);
            throw new RuntimeException("Failed to deserialize DoIP message", e);
        }
    }
    
    /**
     * 写入DoIP消息头部
     */
    private void writeHeader(DataOutputStream dos, Message message) throws IOException {
        // 协议版本
        dos.writeShort(PROTOCOL_VERSION);
        // 逆协议版本
        dos.writeShort((short)~PROTOCOL_VERSION);
        
        // 载荷类型 - 根据服务ID和方法ID确定
        short payloadType = determinePayloadType(message);
        dos.writeShort(payloadType);
        
        // 载荷长度 - 这里先写入0，后续更新
        int payloadLengthPosition = dos.size();
        dos.writeShort(0);
        
        // 保存当前位置，用于计算载荷长度
        int headerEndPosition = dos.size();
        
        // 写入实际载荷
        writePayload(dos, message);
        
        // 计算并更新载荷长度
        int payloadLength = dos.size() - headerEndPosition;
        dos.flush();
        byte[] data = dos.toByteArray();
        
        // 更新载荷长度字段
        data[payloadLengthPosition] = (byte)((payloadLength >> 8) & 0xFF);
        data[payloadLengthPosition + 1] = (byte)(payloadLength & 0xFF);
        
        // 重新构造DataOutputStream
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write(data, 0, HEADER_LENGTH + payloadLength);
        
        // 重置dos为包含正确长度的流
        dos.reset();
        dos.write(baos.toByteArray());
    }
    
    /**
     * 读取DoIP消息头部
     */
    private void readHeader(DataInputStream dis, Message message) throws IOException {
        // 读取协议版本
        short version = dis.readShort();
        // 读取逆协议版本
        short inverseVersion = dis.readShort();
        
        // 验证版本
        if (version != PROTOCOL_VERSION || inverseVersion != (short)~PROTOCOL_VERSION) {
            throw new IOException("Invalid DoIP protocol version");
        }
        
        // 读取载荷类型
        short payloadType = dis.readShort();
        // 读取载荷长度
        short payloadLength = dis.readShort();
        
        // 存储头部信息到消息对象
        message.setProtocolParam("version", version);
        message.setProtocolParam("payloadType", payloadType);
        message.setProtocolParam("payloadLength", payloadLength);
    }
    
    /**
     * 写入应用层数据
     */
    private void writePayload(DataOutputStream dos, Message message) throws IOException {
        // 写入消息ID
        dos.writeLong(message.getMessageId());
        
        // 写入时间戳
        String timestamp = message.getTimestamp() != null ? 
                message.getTimestamp().format(ISO_FORMATTER) : 
                LocalDateTime.now().format(ISO_FORMATTER);
        dos.writeUTF(timestamp);
        
        // 写入源地址和目标地址
        dos.writeUTF(message.getSource() != null ? message.getSource() : "");
        dos.writeUTF(message.getDestination() != null ? message.getDestination() : "");
        
        // 写入服务ID、实例ID和方法ID
        dos.writeLong(message.getServiceId());
        dos.writeInt(message.getInstanceId());
        dos.writeInt(message.getMethodId());
        
        // 写入载荷数据
        byte[] payload = message.getPayload();
        if (payload != null) {
            dos.writeInt(payload.length);
            dos.write(payload);
        } else {
            dos.writeInt(0);
        }
        
        // 写入消息类型
        dos.writeInt(message.getType() != null ? message.getType().ordinal() : 0);
        
        // 写入关联ID（如适用）
        if (message.getCorrelationId() != null) {
            dos.writeUTF(message.getCorrelationId());
        } else {
            dos.writeUTF("");
        }
    }
    
    /**
     * 读取应用层数据
     */
    private void readPayload(DataInputStream dis, Message message) throws IOException {
        // 读取消息ID
        message.setMessageId(dis.readLong());
        
        // 读取时间戳
        String timestampStr = dis.readUTF();
        try {
            message.setTimestamp(LocalDateTime.parse(timestampStr, ISO_FORMATTER));
        } catch (Exception e) {
            message.setTimestamp(LocalDateTime.now());
        }
        
        // 读取源地址和目标地址
        message.setSource(dis.readUTF());
        message.setDestination(dis.readUTF());
        
        // 读取服务ID、实例ID和方法ID
        message.setServiceId(dis.readLong());
        message.setInstanceId(dis.readInt());
        message.setMethodId(dis.readInt());
        
        // 读取载荷数据
        int payloadLength = dis.readInt();
        if (payloadLength > 0) {
            byte[] payload = new byte[payloadLength];
            dis.readFully(payload);
            message.setPayload(payload);
        }
        
        // 读取消息类型
        int typeOrdinal = dis.readInt();
        if (typeOrdinal >= 0 && typeOrdinal < Message.MessageType.values().length) {
            message.setType(Message.MessageType.values()[typeOrdinal]);
        }
        
        // 读取关联ID
        String correlationId = dis.readUTF();
        if (!correlationId.isEmpty()) {
            message.setCorrelationId(correlationId);
        }
    }
    
    /**
     * 根据消息内容确定DoIP载荷类型
     */
    private short determinePayloadType(Message message) {
        // 根据服务ID和方法ID映射到DoIP载荷类型
        // 这里使用简化的映射，实际应用中应根据DoIP标准进行映射
        switch ((int)message.getServiceId()) {
            case 0x0001: // 车辆标识请求
                return 0x0001;
            case 0x0002: // 车辆标识响应
                return 0x0002;
            case 0x0003: // 路由激活请求
                return 0x0003;
            case 0x0004: // 路由激活响应
                return 0x0004;
            case 0x8001: // 诊断消息
                return 0x8001;
            case 0x8002: // 诊断消息响应
                return 0x8002;
            default:
                return 0x0005; // 通用DoIP消息
        }
    }
}