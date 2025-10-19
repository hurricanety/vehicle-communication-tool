package com.vehicle.communication.protocol;

import com.vehicle.communication.message.Message;
import java.util.concurrent.CompletableFuture;

/**
 * 协议处理器接口
 * 简化接口，专注核心功能
 */
public interface ProtocolHandler {
    
    /**
     * 启动协议处理器
     */
    void start();
    
    /**
     * 停止协议处理器
     */
    void stop();
    
    /**
     * 发送消息
     */
    CompletableFuture<Message> sendMessage(Message message);
    
    /**
     * 接收消息
     */
    void receiveMessage(Message message);
    
    /**
     * 获取协议类型
     */
    String getProtocolType();
    
    /**
     * 检查连接状态
     */
    boolean isConnected();
    
    /**
     * 获取处理器状态
     */
    default String getStatus() {
        return isConnected() ? "CONNECTED" : "DISCONNECTED";
    }
}