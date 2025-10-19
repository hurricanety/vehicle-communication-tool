package com.vehicle.communication.core;

import com.vehicle.communication.message.Message;
import com.vehicle.communication.protocol.ProtocolHandler;
import com.vehicle.communication.security.SecurityManager;
import com.vehicle.communication.config.VehicleConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 车载通信核心引擎
 * 简化架构，专注核心功能，适合车载环境
 */
public class VehicleCommunicationCore {
    private static final Logger logger = LoggerFactory.getLogger(VehicleCommunicationCore.class);
    
    // 核心组件
    private final ProtocolEngine protocolEngine;
    private final MessageRouter messageRouter;
    private final SecurityManager securityManager;
    private final VehicleConfig config;
    
    // 状态管理
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ExecutorService executorService;
    
    // 性能统计
    private final PerformanceMonitor performanceMonitor;
    
    public VehicleCommunicationCore(VehicleConfig config) {
        this.config = config;
        this.executorService = Executors.newFixedThreadPool(config.getMaxThreads());
        this.protocolEngine = new ProtocolEngine(config);
        this.messageRouter = new MessageRouter(protocolEngine);
        this.securityManager = new SecurityManager(config);
        this.performanceMonitor = new PerformanceMonitor();
        
        logger.info("Vehicle Communication Core initialized");
    }
    
    /**
     * 启动通信核心
     */
    public void start() {
        if (running.compareAndSet(false, true)) {
            try {
                // 启动协议引擎
                protocolEngine.start();
                
                // 启动消息路由器
                messageRouter.start();
                
                // 启动安全管理器
                securityManager.start();
                
                // 启动性能监控
                performanceMonitor.start();
                
                logger.info("Vehicle Communication Core started successfully");
            } catch (Exception e) {
                running.set(false);
                logger.error("Failed to start Vehicle Communication Core", e);
                throw new RuntimeException("Failed to start communication core", e);
            }
        }
    }
    
    /**
     * 停止通信核心
     */
    public void stop() {
        if (running.compareAndSet(true, false)) {
            try {
                // 停止所有组件
                protocolEngine.stop();
                messageRouter.stop();
                securityManager.stop();
                performanceMonitor.stop();
                
                // 关闭线程池
                executorService.shutdown();
                if (!executorService.awaitTermination(5, TimeUnit.SECONDS)) {
                    executorService.shutdownNow();
                }
                
                logger.info("Vehicle Communication Core stopped");
            } catch (Exception e) {
                logger.error("Error stopping Vehicle Communication Core", e);
            }
        }
    }
    
    /**
     * 发送消息
     */
    public boolean sendMessage(Message message) {
        if (!running.get()) {
            logger.warn("Communication core is not running");
            return false;
        }
        
        try {
            // 安全检查
            if (!securityManager.validateMessage(message)) {
                logger.warn("Message failed security validation: {}", message.getMessageId());
                return false;
            }
            
            // 性能监控
            performanceMonitor.recordMessageSent();
            
            // 路由消息
            return messageRouter.routeMessage(message);
            
        } catch (Exception e) {
            logger.error("Error sending message: {}", message.getMessageId(), e);
            performanceMonitor.recordError();
            return false;
        }
    }
    
    /**
     * 接收消息
     */
    public void receiveMessage(Message message) {
        if (!running.get()) {
            return;
        }
        
        try {
            // 性能监控
            performanceMonitor.recordMessageReceived();
            
            // 处理消息
            messageRouter.handleIncomingMessage(message);
            
        } catch (Exception e) {
            logger.error("Error receiving message: {}", message.getMessageId(), e);
            performanceMonitor.recordError();
        }
    }
    
    /**
     * 获取系统状态
     */
    public SystemStatus getSystemStatus() {
        return new SystemStatus(
            running.get(),
            protocolEngine.getStatus(),
            messageRouter.getStatus(),
            securityManager.getStatus(),
            performanceMonitor.getStatistics()
        );
    }
    
    /**
     * 系统状态类
     */
    public static class SystemStatus {
        private final boolean running;
        private final String protocolStatus;
        private final String routerStatus;
        private final String securityStatus;
        private final Map<String, Object> performanceStats;
        
        public SystemStatus(boolean running, String protocolStatus, String routerStatus, 
                          String securityStatus, Map<String, Object> performanceStats) {
            this.running = running;
            this.protocolStatus = protocolStatus;
            this.routerStatus = routerStatus;
            this.securityStatus = securityStatus;
            this.performanceStats = performanceStats;
        }
        
        // Getters
        public boolean isRunning() { return running; }
        public String getProtocolStatus() { return protocolStatus; }
        public String getRouterStatus() { return routerStatus; }
        public String getSecurityStatus() { return securityStatus; }
        public Map<String, Object> getPerformanceStats() { return performanceStats; }
    }
}


