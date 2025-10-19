package com.vehicle.communication.core;

import com.vehicle.communication.config.VehicleConfig;
import com.vehicle.communication.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 简化的安全管理器
 * 专注核心安全功能，适合车载环境
 */
public class SecurityManager {
    private static final Logger logger = LoggerFactory.getLogger(SecurityManager.class);
    
    private final VehicleConfig config;
    private final AtomicBoolean running = new AtomicBoolean(false);
    
    // 安全统计
    private final AtomicLong messagesValidated = new AtomicLong(0);
    private final AtomicLong securityViolations = new AtomicLong(0);
    
    // 黑名单（简化实现）
    private final ConcurrentHashMap<String, Long> blacklist = new ConcurrentHashMap<>();
    
    public SecurityManager(VehicleConfig config) {
        this.config = config;
    }
    
    /**
     * 启动安全管理器
     */
    public void start() {
        if (running.compareAndSet(false, true)) {
            logger.info("Security manager started");
        }
    }
    
    /**
     * 停止安全管理器
     */
    public void stop() {
        if (running.compareAndSet(true, false)) {
            logger.info("Security manager stopped");
        }
    }
    
    /**
     * 验证消息安全性
     */
    public boolean validateMessage(Message message) {
        if (!running.get()) {
            return false;
        }
        
        try {
            // 检查消息来源是否在黑名单中
            if (isBlacklisted(message.getSource())) {
                logger.warn("Message from blacklisted source: {}", message.getSource());
                securityViolations.incrementAndGet();
                return false;
            }
            
            // 检查消息时间戳（防止重放攻击）
            if (config.isTimestampValidationEnabled()) {
                if (!isValidTimestamp(message)) {
                    logger.warn("Invalid message timestamp: {}", message.getMessageId());
                    securityViolations.incrementAndGet();
                    return false;
                }
            }
            
            // 检查消息完整性
            if (config.isMessageIntegrityEnabled()) {
                if (!validateMessageIntegrity(message)) {
                    logger.warn("Message integrity check failed: {}", message.getMessageId());
                    securityViolations.incrementAndGet();
                    return false;
                }
            }
            
            messagesValidated.incrementAndGet();
            return true;
            
        } catch (Exception e) {
            logger.error("Error validating message: {}", message.getMessageId(), e);
            securityViolations.incrementAndGet();
            return false;
        }
    }
    
    /**
     * 检查是否在黑名单中
     */
    private boolean isBlacklisted(String source) {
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
    
    /**
     * 验证消息时间戳
     */
    private boolean isValidTimestamp(Message message) {
        if (message.getTimestamp() == null) {
            return false;
        }
        
        long messageTime = message.getTimestamp().toEpochSecond(java.time.ZoneOffset.UTC);
        long currentTime = System.currentTimeMillis() / 1000;
        long timeDiff = Math.abs(currentTime - messageTime);
        
        return timeDiff <= config.getMaxTimeDifferenceSeconds();
    }
    
    /**
     * 验证消息完整性（简化实现）
     */
    private boolean validateMessageIntegrity(Message message) {
        // 简化实现：检查必要字段是否存在
        return message.getMessageId() != null && 
               message.getProtocolType() != null && 
               message.getServiceId() > 0;
    }
    
    /**
     * 添加到黑名单
     */
    public void addToBlacklist(String source, long durationMs) {
        blacklist.put(source, System.currentTimeMillis() + durationMs);
        logger.info("Added {} to blacklist for {} ms", source, durationMs);
    }
    
    /**
     * 从黑名单移除
     */
    public void removeFromBlacklist(String source) {
        blacklist.remove(source);
        logger.info("Removed {} from blacklist", source);
    }
    
    /**
     * 获取安全管理器状态
     */
    public String getStatus() {
        if (!running.get()) {
            return "STOPPED";
        }
        
        return String.format("RUNNING (validated: %d, violations: %d)", 
                           messagesValidated.get(), securityViolations.get());
    }
    
    /**
     * 获取安全统计
     */
    public long getMessagesValidated() {
        return messagesValidated.get();
    }
    
    public long getSecurityViolations() {
        return securityViolations.get();
    }
}


