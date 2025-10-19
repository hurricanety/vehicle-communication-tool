package com.vehicle.communication.config;

import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * 车载通信配置类
 * 简化配置管理，专注核心参数
 */
public class VehicleConfig {
    
    // 协议启用配置
    private boolean someIpEnabled = true;
    private boolean doIpEnabled = true;
    private boolean tsnEnabled = false; // TSN需要特殊硬件支持
    
    // 性能配置
    private int maxThreads = 4;
    private int messageQueueSize = 1000;
    private long messageTimeoutMs = 5000;
    
    // 安全配置
    private boolean timestampValidationEnabled = true;
    private boolean messageIntegrityEnabled = true;
    private int maxTimeDifferenceSeconds = 300; // 5分钟
    
    // 网络配置
    private String localIpAddress = "192.168.1.100";
    private int someIpPort = 30490;
    private int doIpPort = 13400;
    private int tsnPort = 30491;
    
    // 自定义配置
    private final Map<String, Object> customConfig = new ConcurrentHashMap<>();
    
    // 构造函数
    public VehicleConfig() {
        // 设置默认配置
        setDefaultConfig();
    }
    
    /**
     * 设置默认配置
     */
    private void setDefaultConfig() {
        // 根据车载环境设置默认值
        customConfig.put("vehicle.ecu.id", "ECU_001");
        customConfig.put("vehicle.ecu.type", "GATEWAY");
        customConfig.put("vehicle.network.priority", "HIGH");
        customConfig.put("vehicle.security.level", "MEDIUM");
    }
    
    // 协议配置
    public boolean isSomeIpEnabled() { return someIpEnabled; }
    public void setSomeIpEnabled(boolean someIpEnabled) { this.someIpEnabled = someIpEnabled; }
    
    public boolean isDoIpEnabled() { return doIpEnabled; }
    public void setDoIpEnabled(boolean doIpEnabled) { this.doIpEnabled = doIpEnabled; }
    
    public boolean isTsnEnabled() { return tsnEnabled; }
    public void setTsnEnabled(boolean tsnEnabled) { this.tsnEnabled = tsnEnabled; }
    
    // 性能配置
    public int getMaxThreads() { return maxThreads; }
    public void setMaxThreads(int maxThreads) { this.maxThreads = maxThreads; }
    
    public int getMessageQueueSize() { return messageQueueSize; }
    public void setMessageQueueSize(int messageQueueSize) { this.messageQueueSize = messageQueueSize; }
    
    public long getMessageTimeoutMs() { return messageTimeoutMs; }
    public void setMessageTimeoutMs(long messageTimeoutMs) { this.messageTimeoutMs = messageTimeoutMs; }
    
    // 安全配置
    public boolean isTimestampValidationEnabled() { return timestampValidationEnabled; }
    public void setTimestampValidationEnabled(boolean timestampValidationEnabled) { 
        this.timestampValidationEnabled = timestampValidationEnabled; 
    }
    
    public boolean isMessageIntegrityEnabled() { return messageIntegrityEnabled; }
    public void setMessageIntegrityEnabled(boolean messageIntegrityEnabled) { 
        this.messageIntegrityEnabled = messageIntegrityEnabled; 
    }
    
    public int getMaxTimeDifferenceSeconds() { return maxTimeDifferenceSeconds; }
    public void setMaxTimeDifferenceSeconds(int maxTimeDifferenceSeconds) { 
        this.maxTimeDifferenceSeconds = maxTimeDifferenceSeconds; 
    }
    
    // 网络配置
    public String getLocalIpAddress() { return localIpAddress; }
    public void setLocalIpAddress(String localIpAddress) { this.localIpAddress = localIpAddress; }
    
    public int getSomeIpPort() { return someIpPort; }
    public void setSomeIpPort(int someIpPort) { this.someIpPort = someIpPort; }
    
    public int getDoIpPort() { return doIpPort; }
    public void setDoIpPort(int doIpPort) { this.doIpPort = doIpPort; }
    
    public int getTsnPort() { return tsnPort; }
    public void setTsnPort(int tsnPort) { this.tsnPort = tsnPort; }
    
    // 自定义配置
    public void setCustomConfig(String key, Object value) {
        customConfig.put(key, value);
    }
    
    public Object getCustomConfig(String key) {
        return customConfig.get(key);
    }
    
    public Object getCustomConfig(String key, Object defaultValue) {
        return customConfig.getOrDefault(key, defaultValue);
    }
    
    /**
     * 验证配置有效性
     */
    public boolean validate() {
        // 检查必要的配置项
        if (maxThreads <= 0) {
            return false;
        }
        
        if (messageQueueSize <= 0) {
            return false;
        }
        
        if (messageTimeoutMs <= 0) {
            return false;
        }
        
        if (maxTimeDifferenceSeconds <= 0) {
            return false;
        }
        
        // 检查至少启用一个协议
        if (!someIpEnabled && !doIpEnabled && !tsnEnabled) {
            return false;
        }
        
        return true;
    }
    
    /**
     * 获取配置摘要
     */
    public String getConfigSummary() {
        return String.format("VehicleConfig{someIp=%s, doIp=%s, tsn=%s, threads=%d, queueSize=%d}", 
                           someIpEnabled, doIpEnabled, tsnEnabled, maxThreads, messageQueueSize);
    }
}


