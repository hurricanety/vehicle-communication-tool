package com.vehicle.communication.core;

import com.vehicle.communication.config.VehicleConfig;
import com.vehicle.communication.protocol.ProtocolHandler;
import com.vehicle.communication.protocol.someip.SomeIpHandler;
import com.vehicle.communication.protocol.doip.DoIpHandler;
import com.vehicle.communication.protocol.tsn.TsnHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 协议引擎 - 管理所有协议处理器
 * 简化设计，专注核心协议
 */
public class ProtocolEngine {
    private static final Logger logger = LoggerFactory.getLogger(ProtocolEngine.class);
    
    private final VehicleConfig config;
    private final Map<String, ProtocolHandler> handlers = new ConcurrentHashMap<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    
    public ProtocolEngine(VehicleConfig config) {
        this.config = config;
        initializeHandlers();
    }
    
    /**
     * 初始化协议处理器
     */
    private void initializeHandlers() {
        // 只初始化必要的协议处理器
        if (config.isSomeIpEnabled()) {
            handlers.put("SOME_IP", new SomeIpHandler(config));
        }
        
        if (config.isDoIpEnabled()) {
            handlers.put("DO_IP", new DoIpHandler(config));
        }
        
        if (config.isTsnEnabled()) {
            handlers.put("TSN", new TsnHandler(config));
        }
        
        logger.info("Initialized {} protocol handlers", handlers.size());
    }
    
    /**
     * 启动协议引擎
     */
    public void start() {
        if (running.compareAndSet(false, true)) {
            try {
                // 启动所有协议处理器
                for (Map.Entry<String, ProtocolHandler> entry : handlers.entrySet()) {
                    String protocolName = entry.getKey();
                    ProtocolHandler handler = entry.getValue();
                    
                    try {
                        handler.start();
                        logger.info("Started {} protocol handler", protocolName);
                    } catch (Exception e) {
                        logger.error("Failed to start {} protocol handler", protocolName, e);
                        // 继续启动其他协议处理器
                    }
                }
                
                logger.info("Protocol engine started with {} active handlers", 
                           handlers.values().stream().mapToInt(h -> h.isConnected() ? 1 : 0).sum());
            } catch (Exception e) {
                running.set(false);
                logger.error("Failed to start protocol engine", e);
                throw new RuntimeException("Failed to start protocol engine", e);
            }
        }
    }
    
    /**
     * 停止协议引擎
     */
    public void stop() {
        if (running.compareAndSet(true, false)) {
            try {
                // 停止所有协议处理器
                for (Map.Entry<String, ProtocolHandler> entry : handlers.entrySet()) {
                    String protocolName = entry.getKey();
                    ProtocolHandler handler = entry.getValue();
                    
                    try {
                        handler.stop();
                        logger.info("Stopped {} protocol handler", protocolName);
                    } catch (Exception e) {
                        logger.error("Failed to stop {} protocol handler", protocolName, e);
                    }
                }
                
                logger.info("Protocol engine stopped");
            } catch (Exception e) {
                logger.error("Error stopping protocol engine", e);
            }
        }
    }
    
    /**
     * 获取协议处理器
     */
    public ProtocolHandler getHandler(String protocolType) {
        return handlers.get(protocolType);
    }
    
    /**
     * 检查协议是否可用
     */
    public boolean isProtocolAvailable(String protocolType) {
        ProtocolHandler handler = handlers.get(protocolType);
        return handler != null && handler.isConnected();
    }
    
    /**
     * 获取系统状态
     */
    public String getStatus() {
        if (!running.get()) {
            return "STOPPED";
        }
        
        int activeHandlers = (int) handlers.values().stream()
                .mapToInt(h -> h.isConnected() ? 1 : 0)
                .sum();
        
        return String.format("RUNNING (%d/%d handlers active)", activeHandlers, handlers.size());
    }
    
    /**
     * 获取所有可用的协议类型
     */
    public String[] getAvailableProtocols() {
        return handlers.entrySet().stream()
                .filter(entry -> entry.getValue().isConnected())
                .map(Map.Entry::getKey)
                .toArray(String[]::new);
    }
}


