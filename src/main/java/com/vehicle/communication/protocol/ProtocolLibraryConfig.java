package com.vehicle.communication.protocol;

import com.vehicle.communication.config.VehicleConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

/**
 * 协议库集成配置
 * 管理真实协议库的配置和初始化
 */
public class ProtocolLibraryConfig {
    private static final Logger logger = LoggerFactory.getLogger(ProtocolLibraryConfig.class);
    
    private final VehicleConfig config;
    private final Map<String, Object> libraryConfigs = new HashMap<>();
    
    public ProtocolLibraryConfig(VehicleConfig config) {
        this.config = config;
        initializeLibraryConfigs();
    }
    
    /**
     * 初始化协议库配置
     */
    private void initializeLibraryConfigs() {
        // SOME/IP库配置
        Map<String, Object> someIpConfig = new HashMap<>();
        someIpConfig.put("application.name", "VehicleCommunication");
        someIpConfig.put("application.version", "1.0.0");
        someIpConfig.put("network.interface", config.getLocalIpAddress());
        someIpConfig.put("network.port", config.getSomeIpPort());
        someIpConfig.put("routing.unicast", true);
        someIpConfig.put("routing.multicast", false);
        someIpConfig.put("logging.level", "INFO");
        libraryConfigs.put("SOME_IP", someIpConfig);
        
        // DoIP库配置
        Map<String, Object> doIpConfig = new HashMap<>();
        doIpConfig.put("network.interface", config.getLocalIpAddress());
        doIpConfig.put("network.port", config.getDoIpPort());
        doIpConfig.put("vehicle.identification", "VIN123456789");
        doIpConfig.put("routing.activation.timeout", 5000);
        doIpConfig.put("diagnostic.session.timeout", 30000);
        libraryConfigs.put("DO_IP", doIpConfig);
        
        // TSN库配置
        Map<String, Object> tsnConfig = new HashMap<>();
        tsnConfig.put("network.interface", config.getLocalIpAddress());
        tsnConfig.put("network.port", config.getTsnPort());
        tsnConfig.put("time.sync.enabled", true);
        tsnConfig.put("time.sync.interval", 1000);
        tsnConfig.put("scheduling.enabled", true);
        tsnConfig.put("scheduling.cycle.time", 100000);
        libraryConfigs.put("TSN", tsnConfig);
        
        logger.info("Protocol library configurations initialized");
    }
    
    /**
     * 获取协议库配置
     */
    public Map<String, Object> getLibraryConfig(String protocolType) {
        return libraryConfigs.get(protocolType);
    }
    
    /**
     * 更新协议库配置
     */
    public void updateLibraryConfig(String protocolType, String key, Object value) {
        Map<String, Object> config = libraryConfigs.get(protocolType);
        if (config != null) {
            config.put(key, value);
            logger.info("Updated {} config: {} = {}", protocolType, key, value);
        }
    }
    
    /**
     * 验证协议库配置
     */
    public boolean validateLibraryConfig(String protocolType) {
        Map<String, Object> config = libraryConfigs.get(protocolType);
        if (config == null) {
            return false;
        }
        
        // 验证必要的配置项
        switch (protocolType) {
            case "SOME_IP":
                return config.containsKey("application.name") &&
                       config.containsKey("network.interface") &&
                       config.containsKey("network.port");
            case "DO_IP":
                return config.containsKey("network.interface") &&
                       config.containsKey("network.port") &&
                       config.containsKey("vehicle.identification");
            case "TSN":
                return config.containsKey("network.interface") &&
                       config.containsKey("network.port") &&
                       config.containsKey("time.sync.enabled");
            default:
                return false;
        }
    }
    
    /**
     * 获取所有协议库配置
     */
    public Map<String, Map<String, Object>> getAllLibraryConfigs() {
        return new HashMap<>(libraryConfigs);
    }
    
    /**
     * 重置协议库配置
     */
    public void resetLibraryConfig(String protocolType) {
        if (libraryConfigs.containsKey(protocolType)) {
            libraryConfigs.remove(protocolType);
            logger.info("Reset {} library configuration", protocolType);
        }
    }
    
    /**
     * 获取协议库状态
     */
    public String getLibraryStatus(String protocolType) {
        Map<String, Object> config = libraryConfigs.get(protocolType);
        if (config == null) {
            return "NOT_CONFIGURED";
        }
        
        if (validateLibraryConfig(protocolType)) {
            return "CONFIGURED";
        } else {
            return "INVALID_CONFIG";
        }
    }
}


