package com.vehicle.communication;

import com.vehicle.communication.config.VehicleConfig;
import com.vehicle.communication.core.VehicleCommunicationCore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 车载通信应用主类
 * 简化启动流程，专注核心功能
 */
public class VehicleCommunicationApplication {
    private static final Logger logger = LoggerFactory.getLogger(VehicleCommunicationApplication.class);
    
    private VehicleCommunicationCore communicationCore;
    private VehicleConfig config;
    
    public static void main(String[] args) {
        VehicleCommunicationApplication app = new VehicleCommunicationApplication();
        app.start();
        
        // 添加关闭钩子
        Runtime.getRuntime().addShutdownHook(new Thread(app::stop));
    }
    
    /**
     * 启动应用
     */
    public void start() {
        try {
            // 加载配置
            config = loadConfiguration();
            
            // 验证配置
            if (!config.validate()) {
                logger.error("Invalid configuration");
                System.exit(1);
            }
            
            logger.info("Starting Vehicle Communication Application");
            logger.info("Configuration: {}", config.getConfigSummary());
            
            // 创建通信核心
            communicationCore = new VehicleCommunicationCore(config);
            
            // 启动通信核心
            communicationCore.start();
            
            logger.info("Vehicle Communication Application started successfully");
            
        } catch (Exception e) {
            logger.error("Failed to start Vehicle Communication Application", e);
            System.exit(1);
        }
    }
    
    /**
     * 停止应用
     */
    public void stop() {
        try {
            logger.info("Stopping Vehicle Communication Application");
            
            if (communicationCore != null) {
                communicationCore.stop();
            }
            
            logger.info("Vehicle Communication Application stopped");
            
        } catch (Exception e) {
            logger.error("Error stopping Vehicle Communication Application", e);
        }
    }
    
    /**
     * 加载配置
     */
    private VehicleConfig loadConfiguration() {
        VehicleConfig config = new VehicleConfig();
        
        // 从系统属性加载配置
        String someIpEnabled = System.getProperty("someip.enabled", "true");
        String doIpEnabled = System.getProperty("doip.enabled", "true");
        String tsnEnabled = System.getProperty("tsn.enabled", "false");
        String maxThreads = System.getProperty("max.threads", "4");
        String localIp = System.getProperty("local.ip", "192.168.1.100");
        
        config.setSomeIpEnabled(Boolean.parseBoolean(someIpEnabled));
        config.setDoIpEnabled(Boolean.parseBoolean(doIpEnabled));
        config.setTsnEnabled(Boolean.parseBoolean(tsnEnabled));
        config.setMaxThreads(Integer.parseInt(maxThreads));
        config.setLocalIpAddress(localIp);
        
        // 设置自定义配置
        config.setCustomConfig("vehicle.ecu.id", System.getProperty("ecu.id", "ECU_001"));
        config.setCustomConfig("vehicle.ecu.type", System.getProperty("ecu.type", "GATEWAY"));
        
        return config;
    }
    
    /**
     * 获取系统状态
     */
    public VehicleCommunicationCore.SystemStatus getSystemStatus() {
        if (communicationCore != null) {
            return communicationCore.getSystemStatus();
        }
        return null;
    }
}


