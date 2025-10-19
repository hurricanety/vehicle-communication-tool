package com.vehicle.communication.core;

import com.vehicle.communication.message.Message;
import com.vehicle.communication.protocol.ProtocolHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 简化的消息路由器
 * 专注核心路由逻辑，移除过度抽象
 */
public class MessageRouter {
    private static final Logger logger = LoggerFactory.getLogger(MessageRouter.class);
    
    private final ProtocolEngine protocolEngine;
    private final AtomicBoolean running = new AtomicBoolean(false);
    
    // 性能统计
    private final AtomicLong messagesRouted = new AtomicLong(0);
    private final AtomicLong routingErrors = new AtomicLong(0);
    
    public MessageRouter(ProtocolEngine protocolEngine) {
        this.protocolEngine = protocolEngine;
    }
    
    /**
     * 启动消息路由器
     */
    public void start() {
        if (running.compareAndSet(false, true)) {
            logger.info("Message router started");
        }
    }
    
    /**
     * 停止消息路由器
     */
    public void stop() {
        if (running.compareAndSet(true, false)) {
            logger.info("Message router stopped");
        }
    }
    
    /**
     * 路由消息到合适的协议处理器
     */
    public boolean routeMessage(Message message) {
        if (!running.get()) {
            logger.warn("Message router is not running");
            return false;
        }
        
        try {
            // 确定目标协议
            String targetProtocol = determineTargetProtocol(message);
            
            // 获取协议处理器
            ProtocolHandler handler = protocolEngine.getHandler(targetProtocol);
            if (handler == null || !handler.isConnected()) {
                logger.warn("No available handler for protocol: {}", targetProtocol);
                return false;
            }
            
            // 发送消息
            handler.sendMessage(message);
            messagesRouted.incrementAndGet();
            
            logger.debug("Message {} routed to {} protocol", message.getMessageId(), targetProtocol);
            return true;
            
        } catch (Exception e) {
            routingErrors.incrementAndGet();
            logger.error("Error routing message: {}", message.getMessageId(), e);
            return false;
        }
    }
    
    /**
     * 处理接收到的消息
     */
    public void handleIncomingMessage(Message message) {
        if (!running.get()) {
            return;
        }
        
        try {
            // 根据消息的协议类型处理
            String protocolType = message.getProtocolType();
            ProtocolHandler handler = protocolEngine.getHandler(protocolType);
            
            if (handler != null) {
                handler.receiveMessage(message);
                logger.debug("Handled incoming message: {}", message.getMessageId());
            } else {
                logger.warn("No handler found for protocol: {}", protocolType);
            }
            
        } catch (Exception e) {
            logger.error("Error handling incoming message: {}", message.getMessageId(), e);
        }
    }
    
    /**
     * 确定目标协议
     * 基于车载通信标准的路由逻辑
     */
    private String determineTargetProtocol(Message message) {
        long serviceId = message.getServiceId();
        
        // 诊断服务 - DoIP协议
        if (serviceId >= 0x10 && serviceId <= 0x3F) {
            return "DO_IP";
        }
        
        // 车辆状态服务 - SOME/IP协议
        if (serviceId >= 0x1000 && serviceId <= 0x1FFF) {
            return "SOME_IP";
        }
        
        // 安全关键服务 - TSN协议
        if (serviceId >= 0x3000 && serviceId <= 0x3FFF) {
            return "TSN";
        }
        
        // 时间敏感消息
        if (message.getProtocolParam("timeSensitive", Boolean.class, false)) {
            return "TSN";
        }
        
        // 大容量数据传输
        if (message.getPayload() != null && message.getPayload().length > 1024) {
            return "DO_IP";
        }
        
        // 默认使用SOME/IP
        return "SOME_IP";
    }
    
    /**
     * 获取路由器状态
     */
    public String getStatus() {
        if (!running.get()) {
            return "STOPPED";
        }
        
        return String.format("RUNNING (routed: %d, errors: %d)", 
                           messagesRouted.get(), routingErrors.get());
    }
    
    /**
     * 获取性能统计
     */
    public long getMessagesRouted() {
        return messagesRouted.get();
    }
    
    public long getRoutingErrors() {
        return routingErrors.get();
    }
}


