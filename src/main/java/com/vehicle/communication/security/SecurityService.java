package com.vehicle.communication.security;

import com.vehicle.communication.message.Message;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 安全服务
 * 提供消息认证、加密和访问控制功能
 */
@Service
@Slf4j
public class SecurityService {

    // 密钥管理
    private final KeyStore keyStore = new KeyStore();
    
    // 访问控制列表
    private final AccessControlList acl = new AccessControlList();
    
    // 安全配置
    private final SecurityConfig config = new SecurityConfig();
    
    // 会话管理
    private final SessionManager sessionManager = new SessionManager();
    
    // 黑名单管理
    private final BlacklistManager blacklistManager = new BlacklistManager();

    /**
     * 验证消息是否可以被处理（安全检查）
     */
    public SecurityResult validateMessage(Message message) {
        // 检查消息来源是否在黑名单中
        if (blacklistManager.isBlacklisted(message.getSource())) {
            log.warn("Message from blacklisted source: {}", message.getSource());
            return new SecurityResult(false, "SOURCE_BLACKLISTED");
        }
        
        // 检查访问权限
        if (!acl.hasPermission(message.getSource(), message.getServiceId(), message.getMethodId())) {
            log.warn("Permission denied for {} to access service {}/method {}", 
                     message.getSource(), message.getServiceId(), message.getMethodId());
            return new SecurityResult(false, "PERMISSION_DENIED");
        }
        
        // 如果需要认证，验证消息签名
        if (config.isAuthenticationRequired(message.getProtocolType())) {
            String signature = message.getProtocolParam("securitySignature", String.class, null);
            if (signature == null || !verifySignature(message, signature)) {
                log.warn("Invalid or missing signature for message: {}", message.getMessageId());
                return new SecurityResult(false, "INVALID_SIGNATURE");
            }
        }
        
        // 检查消息时间戳是否有效（防止重放攻击）
        if (config.isTimestampValidationEnabled() && message.getTimestamp() != null) {
            long timeDiff = java.time.Duration.between(message.getTimestamp(), LocalDateTime.now()).getSeconds();
            if (Math.abs(timeDiff) > config.getMaxTimeDifferenceSeconds()) {
                log.warn("Message timestamp too old or future: {}", timeDiff);
                return new SecurityResult(false, "INVALID_TIMESTAMP");
            }
        }
        
        return new SecurityResult(true, "VALID");
    }

    /**
     * 为消息添加安全签名
     */
    public void signMessage(Message message, String sourceKeyId) {
        try {
            String key = keyStore.getKey(sourceKeyId);
            if (key != null) {
                String signature = generateSignature(message, key);
                message.setProtocolParam("securitySignature", signature);
                message.setProtocolParam("securityKeyId", sourceKeyId);
                message.setProtocolParam("securityTimestamp", System.currentTimeMillis());
            }
        } catch (Exception e) {
            log.error("Failed to sign message: {}", message.getMessageId(), e);
        }
    }

    /**
     * 验证消息签名
     */
    private boolean verifySignature(Message message, String signature) {
        try {
            String keyId = message.getProtocolParam("securityKeyId", String.class, null);
            if (keyId == null) {
                return false;
            }
            
            String key = keyStore.getKey(keyId);
            if (key == null) {
                return false;
            }
            
            String expectedSignature = generateSignature(message, key);
            return signature.equals(expectedSignature);
        } catch (Exception e) {
            log.error("Error verifying signature", e);
            return false;
        }
    }

    /**
     * 生成消息签名
     */
    private String generateSignature(Message message, String key) throws NoSuchAlgorithmException {
        // 创建签名字符串：消息ID + 协议类型 + 服务ID + 实例ID + 方法ID + 时间戳 + 密钥
        StringBuilder sb = new StringBuilder();
        sb.append(message.getMessageId())
          .append(message.getProtocolType())
          .append(message.getServiceId())
          .append(message.getInstanceId())
          .append(message.getMethodId())
          .append(message.getTimestamp() != null ? message.getTimestamp().toString() : "")
          .append(key);
        
        // 使用SHA-256生成哈希
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
        
        // 转换为Base64字符串
        return Base64.getEncoder().encodeToString(hash);
    }

    /**
     * 加密消息载荷
     */
    public void encryptPayload(Message message, String encryptionKeyId) {
        if (message.getPayload() == null || message.getPayload().length == 0) {
            return;
        }
        
        try {
            String key = keyStore.getEncryptionKey(encryptionKeyId);
            if (key != null) {
                // 简单的XOR加密实现（实际项目中应使用更安全的加密算法）
                byte[] encrypted = xorEncrypt(message.getPayload(), key.getBytes(StandardCharsets.UTF_8));
                message.setPayload(encrypted);
                message.setProtocolParam("encrypted", true);
                message.setProtocolParam("encryptionKeyId", encryptionKeyId);
            }
        } catch (Exception e) {
            log.error("Failed to encrypt payload for message: {}", message.getMessageId(), e);
        }
    }

    /**
     * 解密消息载荷
     */
    public void decryptPayload(Message message) {
        Boolean encrypted = message.getProtocolParam("encrypted", Boolean.class, false);
        if (!encrypted || message.getPayload() == null) {
            return;
        }
        
        try {
            String keyId = message.getProtocolParam("encryptionKeyId", String.class, null);
            if (keyId != null) {
                String key = keyStore.getEncryptionKey(keyId);
                if (key != null) {
                    // 解密
                    byte[] decrypted = xorEncrypt(message.getPayload(), key.getBytes(StandardCharsets.UTF_8));
                    message.setPayload(decrypted);
                    message.setProtocolParam("encrypted", false);
                }
            }
        } catch (Exception e) {
            log.error("Failed to decrypt payload for message: {}", message.getMessageId(), e);
        }
    }

    /**
     * 简单的XOR加密（仅用于演示，实际应使用更强的加密算法）
     */
    private byte[] xorEncrypt(byte[] data, byte[] key) {
        byte[] result = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            result[i] = (byte) (data[i] ^ key[i % key.length]);
        }
        return result;
    }

    /**
     * 添加访问控制规则
     */
    public void addAccessRule(String source, long serviceId, long methodId, boolean allow) {
        acl.addRule(source, serviceId, methodId, allow);
    }

    /**
     * 启用/禁用认证
     */
    public void setAuthenticationRequired(String protocolType, boolean required) {
        config.setAuthenticationRequired(protocolType, required);
    }

    /**
     * 启用/禁用时间戳验证
     */
    public void setTimestampValidationEnabled(boolean enabled) {
        config.setTimestampValidationEnabled(enabled);
    }

    /**
     * 添加到黑名单
     */
    public void addToBlacklist(String source, long durationMs) {
        blacklistManager.add(source, durationMs);
    }

    /**
     * 从黑名单移除
     */
    public void removeFromBlacklist(String source) {
        blacklistManager.remove(source);
    }

    /**
     * 生成新的安全会话
     */
    public String createSession(String clientId) {
        return sessionManager.createSession(clientId);
    }

    /**
     * 验证会话是否有效
     */
    public boolean validateSession(String sessionId) {
        return sessionManager.isValid(sessionId);
    }

    /**
     * 安全检查结果
     */
    @Data
    public static class SecurityResult {
        private final boolean valid;
        private final String reason;
    }

    /**
     * 密钥存储
     */
    private static class KeyStore {
        private final Map<String, String> signatureKeys = new ConcurrentHashMap<>();
        private final Map<String, String> encryptionKeys = new ConcurrentHashMap<>();

        public KeyStore() {
            // 初始化默认密钥（实际项目中应从安全存储中加载）
            signatureKeys.put("default", "vehicleCommunicationDefaultKey");
            encryptionKeys.put("default", "vehicleCommunicationEncryptionKey");
        }

        public String getKey(String keyId) {
            return signatureKeys.get(keyId);
        }

        public String getEncryptionKey(String keyId) {
            return encryptionKeys.get(keyId);
        }

        public void addKey(String keyId, String key) {
            signatureKeys.put(keyId, key);
        }

        public void addEncryptionKey(String keyId, String key) {
            encryptionKeys.put(keyId, key);
        }
    }

    /**
     * 访问控制列表
     */
    private static class AccessControlList {
        private final Map<String, Map<String, Boolean>> permissions = new ConcurrentHashMap<>();

        public void addRule(String source, long serviceId, long methodId, boolean allow) {
            String key = source + ":" + serviceId + ":" + methodId;
            permissions.put(key, Map.of("allow", allow));
        }

        public boolean hasPermission(String source, long serviceId, long methodId) {
            // 先检查特定权限
            String specificKey = source + ":" + serviceId + ":" + methodId;
            Map<String, Boolean> specificPerm = permissions.get(specificKey);
            if (specificPerm != null) {
                return specificPerm.getOrDefault("allow", false);
            }

            // 检查服务级权限
            String serviceKey = source + ":" + serviceId + ":*";
            Map<String, Boolean> servicePerm = permissions.get(serviceKey);
            if (servicePerm != null) {
                return servicePerm.getOrDefault("allow", false);
            }

            // 默认拒绝
            return false;
        }
    }

    /**
     * 安全配置
     */
    private static class SecurityConfig {
        private final Map<String, Boolean> protocolAuthRequired = new ConcurrentHashMap<>();
        private boolean timestampValidationEnabled = true;
        private int maxTimeDifferenceSeconds = 300; // 5分钟

        public SecurityConfig() {
            // 默认配置
            protocolAuthRequired.put("DO_IP", true); // DoIP默认需要认证
            protocolAuthRequired.put("SOME_IP", false); // SOME/IP默认不需要
            protocolAuthRequired.put("DDS", false); // DDS默认不需要
            protocolAuthRequired.put("TSN", true); // TSN默认需要认证
        }

        public boolean isAuthenticationRequired(String protocolType) {
            return protocolAuthRequired.getOrDefault(protocolType, false);
        }

        public void setAuthenticationRequired(String protocolType, boolean required) {
            protocolAuthRequired.put(protocolType, required);
        }

        public boolean isTimestampValidationEnabled() {
            return timestampValidationEnabled;
        }

        public void setTimestampValidationEnabled(boolean enabled) {
            this.timestampValidationEnabled = enabled;
        }

        public int getMaxTimeDifferenceSeconds() {
            return maxTimeDifferenceSeconds;
        }

        public void setMaxTimeDifferenceSeconds(int seconds) {
            this.maxTimeDifferenceSeconds = seconds;
        }
    }

    /**
     * 会话管理器
     */
    private static class SessionManager {
        private final Map<String, Session> sessions = new ConcurrentHashMap<>();
        private final long defaultSessionTimeoutMs = 3600000; // 1小时

        public String createSession(String clientId) {
            String sessionId = generateSessionId();
            Session session = new Session(sessionId, clientId, System.currentTimeMillis() + defaultSessionTimeoutMs);
            sessions.put(sessionId, session);
            return sessionId;
        }

        public boolean isValid(String sessionId) {
            Session session = sessions.get(sessionId);
            if (session != null && session.getExpiryTime() > System.currentTimeMillis()) {
                // 更新会话过期时间
                session.setExpiryTime(System.currentTimeMillis() + defaultSessionTimeoutMs);
                return true;
            }
            // 清理过期会话
            if (session != null) {
                sessions.remove(sessionId);
            }
            return false;
        }

        private String generateSessionId() {
            return Base64.getEncoder().encodeToString(
                (System.currentTimeMillis() + "-" + Math.random()).getBytes(StandardCharsets.UTF_8)
            );
        }

        @Data
        private static class Session {
            private final String sessionId;
            private final String clientId;
            private long expiryTime;
        }
    }

    /**
     * 黑名单管理器
     */
    private static class BlacklistManager {
        private final Map<String, Long> blacklist = new ConcurrentHashMap<>();

        public void add(String source, long durationMs) {
            blacklist.put(source, System.currentTimeMillis() + durationMs);
        }

        public void remove(String source) {
            blacklist.remove(source);
        }

        public boolean isBlacklisted(String source) {
            Long expiryTime = blacklist.get(source);
            if (expiryTime != null) {
                if (expiryTime > System.currentTimeMillis()) {
                    return true;
                } else {
                    // 清理过期黑名单记录
                    blacklist.remove(source);
                }
            }
            return false;
        }
    }
}