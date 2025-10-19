package com.vehicle.communication.protocol;

import com.vehicle.communication.message.Message;

/**
 * 消息监听器接口，用于接收和处理接收到的消息
 */
public interface MessageListener {

    /**
     * 当接收到消息时调用
     * @param message 接收到的消息
     */
    void onMessageReceived(Message message);

    /**
     * 当消息发送成功时调用
     * @param message 发送成功的消息
     */
    void onMessageSent(Message message);

    /**
     * 当消息发送失败时调用
     * @param message 发送失败的消息
     * @param error 错误信息
     */
    void onMessageFailed(Message message, Throwable error);

    /**
     * 当连接状态改变时调用
     * @param connected 新的连接状态
     * @param protocolType 协议类型
     */
    void onConnectionStateChanged(boolean connected, String protocolType);

}