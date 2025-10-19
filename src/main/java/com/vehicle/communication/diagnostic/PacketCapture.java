package com.vehicle.communication.diagnostic;

import com.vehicle.communication.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 报文抓包器
 */
@Component
public class PacketCapture {
    private static final Logger logger = LoggerFactory.getLogger(PacketCapture.class);
    private final AtomicBoolean isCapturing = new AtomicBoolean(false);
    private final List<CapturedPacket> capturedPackets = new CopyOnWriteArrayList<>();
    private OutputStream captureFileStream;
    private DateTimeFormatter timestampFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    /**
     * 开始抓包
     */
    public synchronized void startCapture(String captureFilePath) {
        if (isCapturing.get()) {
            logger.warn("Packet capture is already running");
            return;
        }

        try {
            capturedPackets.clear();
            if (captureFilePath != null) {
                captureFileStream = new FileOutputStream(captureFilePath, false);
            }
            isCapturing.set(true);
            logger.info("Packet capture started" + (captureFilePath != null ? " to file: " + captureFilePath : ""));
        } catch (IOException e) {
            logger.error("Failed to start packet capture", e);
            throw new RuntimeException("Failed to start packet capture", e);
        }
    }

    /**
     * 停止抓包
     */
    public synchronized void stopCapture() {
        if (!isCapturing.get()) {
            return;
        }

        try {
            if (captureFileStream != null) {
                captureFileStream.close();
                captureFileStream = null;
            }
            isCapturing.set(false);
            logger.info("Packet capture stopped. Captured {} packets", capturedPackets.size());
        } catch (IOException e) {
            logger.error("Failed to stop packet capture", e);
        }
    }

    /**
     * 捕获数据包
     */
    public void capturePacket(Message message) {
        if (!isCapturing.get()) {
            return;
        }

        try {
            CapturedPacket packet = new CapturedPacket(message);
            capturedPackets.add(packet);

            // 写入文件
            if (captureFileStream != null) {
                String packetLine = formatPacketForFile(packet) + "\n";
                captureFileStream.write(packetLine.getBytes("UTF-8"));
                captureFileStream.flush();
            }
        } catch (Exception e) {
            logger.error("Error capturing packet", e);
        }
    }

    /**
     * 获取捕获的数据包
     */
    public List<CapturedPacket> getCapturedPackets() {
        return new ArrayList<>(capturedPackets);
    }

    /**
     * 清空捕获的数据包
     */
    public void clearCapturedPackets() {
        capturedPackets.clear();
    }

    /**
     * 保存捕获的数据包到文件
     */
    public void saveCapturedPackets(String filePath) {
        try (FileWriter writer = new FileWriter(filePath)) {
            for (CapturedPacket packet : capturedPackets) {
                writer.write(formatPacketForFile(packet) + "\n");
            }
            logger.info("Saved {} captured packets to {}", capturedPackets.size(), filePath);
        } catch (IOException e) {
            logger.error("Failed to save captured packets", e);
            throw new RuntimeException("Failed to save captured packets", e);
        }
    }

    /**
     * 格式化数据包为文件格式
     */
    private String formatPacketForFile(CapturedPacket packet) {
        return String.format("[%s] %s %s %s->%s Service:0x%X Instance:0x%X Method:0x%X Size:%d",
                packet.getTimestamp().format(timestampFormatter),
                packet.getDirection(),
                packet.getProtocolType(),
                packet.getSource(),
                packet.getDestination(),
                packet.getServiceId(),
                packet.getInstanceId(),
                packet.getMethodId(),
                packet.getPayload().length);
    }

    /**
     * 获取抓包状态
     */
    public boolean isCapturing() {
        return isCapturing.get();
    }

    /**
     * 捕获的数据包类
     */
    public static class CapturedPacket {
        private final Message message;
        private final LocalDateTime captureTime;

        public CapturedPacket(Message message) {
            this.message = message;
            this.captureTime = LocalDateTime.now();
        }

        public Message getMessage() {
            return message;
        }

        public LocalDateTime getTimestamp() {
            return captureTime;
        }

        public String getDirection() {
            return message.getDirection().name();
        }

        public String getProtocolType() {
            return message.getProtocolType();
        }

        public String getSource() {
            return message.getSource();
        }

        public String getDestination() {
            return message.getDestination();
        }

        public long getServiceId() {
            return message.getServiceId();
        }

        public long getInstanceId() {
            return message.getInstanceId();
        }

        public long getMethodId() {
            return message.getMethodId();
        }

        public byte[] getPayload() {
            return message.getPayload();
        }
    }
}