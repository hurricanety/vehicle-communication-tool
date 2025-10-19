package com.vehicle.communication.ota;

import com.vehicle.communication.message.Message;
import com.vehicle.communication.message.VehicleMessageRouter;
import com.vehicle.communication.protocol.ProtocolHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * OTA固件升级服务
 * 支持车载ECU的固件升级通信功能
 */
@Service
public class OtaService {
    private static final Logger logger = LoggerFactory.getLogger(OtaService.class);
    
    @Autowired
    private VehicleMessageRouter vehicleMessageRouter;
    
    @Autowired
    private Map<String, ProtocolHandler> protocolHandlers;
    
    // OTA会话管理
    private final Map<String, OtaSession> activeSessions = new ConcurrentHashMap<>();
    // 固件版本管理
    private final Map<String, FirmwareVersion> firmwareVersions = new ConcurrentHashMap<>();
    // 升级任务管理
    private final Map<String, OtaTask> upgradeTasks = new ConcurrentHashMap<>();
    
    // 固件存储路径
    private final String firmwareStoragePath = "firmware/";
    // 最大固件文件大小 (100MB)
    private final long MAX_FIRMWARE_SIZE = 100 * 1024 * 1024;
    // 分片大小 (1MB)
    private final int CHUNK_SIZE = 1024 * 1024;
    
    /**
     * 初始化OTA服务
     */
    public void initialize() {
        // 创建固件存储目录
        try {
            Path firmwareDir = Paths.get(firmwareStoragePath);
            if (!Files.exists(firmwareDir)) {
                Files.createDirectories(firmwareDir);
            }
        } catch (IOException e) {
            logger.error("Failed to create firmware storage directory", e);
        }
        
        // 初始化默认固件版本
        initializeDefaultFirmwareVersions();
        
        logger.info("OTA service initialized successfully");
    }
    
    /**
     * 初始化默认固件版本
     */
    private void initializeDefaultFirmwareVersions() {
        // 发动机控制单元固件
        registerFirmwareVersion("ECU_ENGINE", "1.0.0", "Engine Control Unit v1.0.0", "engine_ecu_v1.0.0.bin");
        registerFirmwareVersion("ECU_ENGINE", "1.1.0", "Engine Control Unit v1.1.0", "engine_ecu_v1.1.0.bin");
        
        // 制动系统固件
        registerFirmwareVersion("ECU_BRAKE", "2.0.0", "Brake System v2.0.0", "brake_system_v2.0.0.bin");
        registerFirmwareVersion("ECU_BRAKE", "2.1.0", "Brake System v2.1.0", "brake_system_v2.1.0.bin");
        
        // 信息娱乐系统固件
        registerFirmwareVersion("ECU_INFOTAINMENT", "3.0.0", "Infotainment System v3.0.0", "infotainment_v3.0.0.bin");
        registerFirmwareVersion("ECU_INFOTAINMENT", "3.1.0", "Infotainment System v3.1.0", "infotainment_v3.1.0.bin");
        
        // 自动驾驶系统固件
        registerFirmwareVersion("ECU_ADAS", "4.0.0", "ADAS System v4.0.0", "adas_system_v4.0.0.bin");
        registerFirmwareVersion("ECU_ADAS", "4.1.0", "ADAS System v4.1.0", "adas_system_v4.1.0.bin");
    }
    
    /**
     * 注册固件版本
     */
    public void registerFirmwareVersion(String ecuId, String version, String description, String fileName) {
        FirmwareVersion firmwareVersion = new FirmwareVersion(ecuId, version, description, fileName);
        firmwareVersions.put(ecuId + "_" + version, firmwareVersion);
        logger.info("Registered firmware version: {} {} - {}", ecuId, version, description);
    }
    
    /**
     * 查询ECU固件版本
     */
    public CompletableFuture<OtaResponse> queryFirmwareVersion(String ecuId) {
        CompletableFuture<OtaResponse> future = new CompletableFuture<>();
        
        try {
            // 创建查询消息
            Message message = createOtaMessage(0x4001, "FIRMWARE_VERSION_QUERY", ecuId);
            message.setPayload(("ECU_ID:" + ecuId).getBytes());
            
            // 发送查询请求
            CompletableFuture<Message> responseFuture = vehicleMessageRouter.sendMessage(message);
            
            responseFuture.thenAccept(response -> {
                try {
                    String responseData = new String(response.getPayload());
                    OtaResponse otaResponse = parseFirmwareVersionResponse(responseData);
                    future.complete(otaResponse);
                } catch (Exception e) {
                    future.completeExceptionally(e);
                }
            }).exceptionally(throwable -> {
                future.completeExceptionally(throwable);
                return null;
            });
            
        } catch (Exception e) {
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    /**
     * 开始固件升级
     */
    public CompletableFuture<OtaResponse> startFirmwareUpgrade(String ecuId, String targetVersion) {
        CompletableFuture<OtaResponse> future = new CompletableFuture<>();
        
        try {
            // 检查目标版本是否存在
            String versionKey = ecuId + "_" + targetVersion;
            FirmwareVersion targetFirmware = firmwareVersions.get(versionKey);
            if (targetFirmware == null) {
                future.completeExceptionally(new IllegalArgumentException("Target firmware version not found: " + targetVersion));
                return future;
            }
            
            // 创建OTA会话
            String sessionId = UUID.randomUUID().toString();
            OtaSession session = new OtaSession(sessionId, ecuId, targetVersion, targetFirmware);
            activeSessions.put(sessionId, session);
            
            // 创建升级任务
            OtaTask task = new OtaTask(sessionId, ecuId, targetVersion, OtaTaskStatus.INITIATED);
            upgradeTasks.put(sessionId, task);
            
            // 发送升级开始消息
            Message message = createOtaMessage(0x4002, "FIRMWARE_UPGRADE_START", ecuId);
            String upgradeData = String.format("ECU_ID:%s,TARGET_VERSION:%s,SESSION_ID:%s", 
                                             ecuId, targetVersion, sessionId);
            message.setPayload(upgradeData.getBytes());
            
            CompletableFuture<Message> responseFuture = vehicleMessageRouter.sendMessage(message);
            
            responseFuture.thenAccept(response -> {
                try {
                    String responseData = new String(response.getPayload());
                    OtaResponse otaResponse = parseOtaResponse(responseData);
                    otaResponse.setSessionId(sessionId);
                    future.complete(otaResponse);
                } catch (Exception e) {
                    future.completeExceptionally(e);
                }
            }).exceptionally(throwable -> {
                future.completeExceptionally(throwable);
                return null;
            });
            
        } catch (Exception e) {
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    /**
     * 下载固件文件
     */
    public CompletableFuture<OtaResponse> downloadFirmware(String sessionId, int chunkIndex) {
        CompletableFuture<OtaResponse> future = new CompletableFuture<>();
        
        try {
            OtaSession session = activeSessions.get(sessionId);
            if (session == null) {
                future.completeExceptionally(new IllegalArgumentException("OTA session not found: " + sessionId));
                return future;
            }
            
            // 读取固件文件分片
            byte[] chunkData = readFirmwareChunk(session.getFirmwareVersion().getFileName(), chunkIndex);
            if (chunkData == null) {
                future.completeExceptionally(new IOException("Failed to read firmware chunk: " + chunkIndex));
                return future;
            }
            
            // 计算分片校验和
            String checksum = calculateChecksum(chunkData);
            
            // 创建下载消息
            Message message = createOtaMessage(0x4003, "FIRMWARE_DOWNLOAD", session.getEcuId());
            String downloadData = String.format("SESSION_ID:%s,CHUNK_INDEX:%d,CHUNK_SIZE:%d,CHECKSUM:%s", 
                                              sessionId, chunkIndex, chunkData.length, checksum);
            message.setPayload(downloadData.getBytes());
            
            // 发送固件分片
            CompletableFuture<Message> responseFuture = vehicleMessageRouter.sendMessage(message);
            
            responseFuture.thenAccept(response -> {
                try {
                    String responseData = new String(response.getPayload());
                    OtaResponse otaResponse = parseOtaResponse(responseData);
                    otaResponse.setChunkIndex(chunkIndex);
                    otaResponse.setChunkSize(chunkData.length);
                    otaResponse.setChecksum(checksum);
                    future.complete(otaResponse);
                } catch (Exception e) {
                    future.completeExceptionally(e);
                }
            }).exceptionally(throwable -> {
                future.completeExceptionally(throwable);
                return null;
            });
            
        } catch (Exception e) {
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    /**
     * 安装固件
     */
    public CompletableFuture<OtaResponse> installFirmware(String sessionId) {
        CompletableFuture<OtaResponse> future = new CompletableFuture<>();
        
        try {
            OtaSession session = activeSessions.get(sessionId);
            if (session == null) {
                future.completeExceptionally(new IllegalArgumentException("OTA session not found: " + sessionId));
                return future;
            }
            
            // 更新任务状态
            OtaTask task = upgradeTasks.get(sessionId);
            if (task != null) {
                task.setStatus(OtaTaskStatus.INSTALLING);
            }
            
            // 创建安装消息
            Message message = createOtaMessage(0x4004, "FIRMWARE_INSTALL", session.getEcuId());
            String installData = String.format("SESSION_ID:%s,TARGET_VERSION:%s", 
                                             sessionId, session.getTargetVersion());
            message.setPayload(installData.getBytes());
            
            // 发送安装请求
            CompletableFuture<Message> responseFuture = vehicleMessageRouter.sendMessage(message);
            
            responseFuture.thenAccept(response -> {
                try {
                    String responseData = new String(response.getPayload());
                    OtaResponse otaResponse = parseOtaResponse(responseData);
                    future.complete(otaResponse);
                } catch (Exception e) {
                    future.completeExceptionally(e);
                }
            }).exceptionally(throwable -> {
                future.completeExceptionally(throwable);
                return null;
            });
            
        } catch (Exception e) {
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    /**
     * 激活固件
     */
    public CompletableFuture<OtaResponse> activateFirmware(String sessionId) {
        CompletableFuture<OtaResponse> future = new CompletableFuture<>();
        
        try {
            OtaSession session = activeSessions.get(sessionId);
            if (session == null) {
                future.completeExceptionally(new IllegalArgumentException("OTA session not found: " + sessionId));
                return future;
            }
            
            // 更新任务状态
            OtaTask task = upgradeTasks.get(sessionId);
            if (task != null) {
                task.setStatus(OtaTaskStatus.ACTIVATING);
            }
            
            // 创建激活消息
            Message message = createOtaMessage(0x4005, "FIRMWARE_ACTIVATE", session.getEcuId());
            String activateData = String.format("SESSION_ID:%s,TARGET_VERSION:%s", 
                                              sessionId, session.getTargetVersion());
            message.setPayload(activateData.getBytes());
            
            // 发送激活请求
            CompletableFuture<Message> responseFuture = vehicleMessageRouter.sendMessage(message);
            
            responseFuture.thenAccept(response -> {
                try {
                    String responseData = new String(response.getPayload());
                    OtaResponse otaResponse = parseOtaResponse(responseData);
                    
                    // 更新任务状态为完成
                    if (task != null) {
                        task.setStatus(OtaTaskStatus.COMPLETED);
                        task.setCompletedAt(LocalDateTime.now());
                    }
                    
                    // 清理会话
                    activeSessions.remove(sessionId);
                    
                    future.complete(otaResponse);
                } catch (Exception e) {
                    future.completeExceptionally(e);
                }
            }).exceptionally(throwable -> {
                future.completeExceptionally(throwable);
                return null;
            });
            
        } catch (Exception e) {
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    /**
     * 获取升级任务状态
     */
    public OtaTask getUpgradeTaskStatus(String sessionId) {
        return upgradeTasks.get(sessionId);
    }
    
    /**
     * 获取所有活跃的OTA会话
     */
    public Map<String, OtaSession> getActiveSessions() {
        return new HashMap<>(activeSessions);
    }
    
    /**
     * 获取所有升级任务
     */
    public Map<String, OtaTask> getAllUpgradeTasks() {
        return new HashMap<>(upgradeTasks);
    }
    
    /**
     * 创建OTA消息
     */
    private Message createOtaMessage(long serviceId, String operation, String ecuId) {
        Message message = new Message();
        message.setServiceId(serviceId);
        message.setInstanceId(1);
        message.setMethodId(1);
        message.setProtocolType("SOME_IP");
        message.setType(Message.MessageType.REQUEST);
        message.setSource("OTA_SERVICE");
        message.setDestination(ecuId);
        message.setTimestamp(LocalDateTime.now());
        message.setMessageId(UUID.randomUUID().toString());
        
        // 设置OTA特定参数
        message.setProtocolParam("operation", operation);
        message.setProtocolParam("ecuId", ecuId);
        message.setProtocolParam("messageType", "OTA_UPDATE");
        
        return message;
    }
    
    /**
     * 读取固件文件分片
     */
    private byte[] readFirmwareChunk(String fileName, int chunkIndex) {
        try {
            Path filePath = Paths.get(firmwareStoragePath + fileName);
            if (!Files.exists(filePath)) {
                logger.error("Firmware file not found: {}", fileName);
                return null;
            }
            
            long fileSize = Files.size(filePath);
            long startOffset = (long) chunkIndex * CHUNK_SIZE;
            
            if (startOffset >= fileSize) {
                return null; // 没有更多分片
            }
            
            long endOffset = Math.min(startOffset + CHUNK_SIZE, fileSize);
            int chunkSize = (int) (endOffset - startOffset);
            
            byte[] chunk = new byte[chunkSize];
            try (RandomAccessFile file = new RandomAccessFile(filePath.toFile(), "r")) {
                file.seek(startOffset);
                file.read(chunk, 0, chunkSize);
            }
            
            return chunk;
        } catch (IOException e) {
            logger.error("Failed to read firmware chunk", e);
            return null;
        }
    }
    
    /**
     * 计算校验和
     */
    private String calculateChecksum(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(data);
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            logger.error("SHA-256 algorithm not available", e);
            return "";
        }
    }
    
    /**
     * 解析固件版本响应
     */
    private OtaResponse parseFirmwareVersionResponse(String responseData) {
        OtaResponse response = new OtaResponse();
        response.setSuccess(true);
        response.setMessage("Firmware version query successful");
        
        // 解析响应数据
        String[] parts = responseData.split(",");
        for (String part : parts) {
            String[] keyValue = part.split(":");
            if (keyValue.length == 2) {
                String key = keyValue[0].trim();
                String value = keyValue[1].trim();
                
                switch (key) {
                    case "CURRENT_VERSION":
                        response.setCurrentVersion(value);
                        break;
                    case "ECU_ID":
                        response.setEcuId(value);
                        break;
                    case "STATUS":
                        response.setStatus(value);
                        break;
                }
            }
        }
        
        return response;
    }
    
    /**
     * 解析OTA响应
     */
    private OtaResponse parseOtaResponse(String responseData) {
        OtaResponse response = new OtaResponse();
        response.setSuccess(true);
        response.setMessage("OTA operation successful");
        
        // 解析响应数据
        String[] parts = responseData.split(",");
        for (String part : parts) {
            String[] keyValue = part.split(":");
            if (keyValue.length == 2) {
                String key = keyValue[0].trim();
                String value = keyValue[1].trim();
                
                switch (key) {
                    case "STATUS":
                        response.setStatus(value);
                        break;
                    case "PROGRESS":
                        response.setProgress(Integer.parseInt(value));
                        break;
                    case "MESSAGE":
                        response.setMessage(value);
                        break;
                }
            }
        }
        
        return response;
    }
    
    /**
     * OTA会话类
     */
    public static class OtaSession {
        private final String sessionId;
        private final String ecuId;
        private final String targetVersion;
        private final FirmwareVersion firmwareVersion;
        private final LocalDateTime createdAt;
        
        public OtaSession(String sessionId, String ecuId, String targetVersion, FirmwareVersion firmwareVersion) {
            this.sessionId = sessionId;
            this.ecuId = ecuId;
            this.targetVersion = targetVersion;
            this.firmwareVersion = firmwareVersion;
            this.createdAt = LocalDateTime.now();
        }
        
        public String getSessionId() { return sessionId; }
        public String getEcuId() { return ecuId; }
        public String getTargetVersion() { return targetVersion; }
        public FirmwareVersion getFirmwareVersion() { return firmwareVersion; }
        public LocalDateTime getCreatedAt() { return createdAt; }
    }
    
    /**
     * 固件版本类
     */
    public static class FirmwareVersion {
        private final String ecuId;
        private final String version;
        private final String description;
        private final String fileName;
        
        public FirmwareVersion(String ecuId, String version, String description, String fileName) {
            this.ecuId = ecuId;
            this.version = version;
            this.description = description;
            this.fileName = fileName;
        }
        
        public String getEcuId() { return ecuId; }
        public String getVersion() { return version; }
        public String getDescription() { return description; }
        public String getFileName() { return fileName; }
    }
    
    /**
     * OTA任务类
     */
    public static class OtaTask {
        private final String sessionId;
        private final String ecuId;
        private final String targetVersion;
        private OtaTaskStatus status;
        private final LocalDateTime createdAt;
        private LocalDateTime completedAt;
        
        public OtaTask(String sessionId, String ecuId, String targetVersion, OtaTaskStatus status) {
            this.sessionId = sessionId;
            this.ecuId = ecuId;
            this.targetVersion = targetVersion;
            this.status = status;
            this.createdAt = LocalDateTime.now();
        }
        
        public String getSessionId() { return sessionId; }
        public String getEcuId() { return ecuId; }
        public String getTargetVersion() { return targetVersion; }
        public OtaTaskStatus getStatus() { return status; }
        public void setStatus(OtaTaskStatus status) { this.status = status; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public LocalDateTime getCompletedAt() { return completedAt; }
        public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
    }
    
    /**
     * OTA任务状态枚举
     */
    public enum OtaTaskStatus {
        INITIATED,      // 已发起
        DOWNLOADING,    // 下载中
        INSTALLING,     // 安装中
        ACTIVATING,     // 激活中
        COMPLETED,      // 已完成
        FAILED,         // 失败
        CANCELLED       // 已取消
    }
    
    /**
     * OTA响应类
     */
    public static class OtaResponse {
        private boolean success;
        private String message;
        private String status;
        private String ecuId;
        private String currentVersion;
        private String sessionId;
        private int progress;
        private int chunkIndex;
        private int chunkSize;
        private String checksum;
        
        // Getters and Setters
        public boolean isSuccess() { return success; }
        public void setSuccess(boolean success) { this.success = success; }
        
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
        
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        
        public String getEcuId() { return ecuId; }
        public void setEcuId(String ecuId) { this.ecuId = ecuId; }
        
        public String getCurrentVersion() { return currentVersion; }
        public void setCurrentVersion(String currentVersion) { this.currentVersion = currentVersion; }
        
        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }
        
        public int getProgress() { return progress; }
        public void setProgress(int progress) { this.progress = progress; }
        
        public int getChunkIndex() { return chunkIndex; }
        public void setChunkIndex(int chunkIndex) { this.chunkIndex = chunkIndex; }
        
        public int getChunkSize() { return chunkSize; }
        public void setChunkSize(int chunkSize) { this.chunkSize = chunkSize; }
        
        public String getChecksum() { return checksum; }
        public void setChecksum(String checksum) { this.checksum = checksum; }
    }
}
