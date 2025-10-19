package com.vehicle.communication.config;

import lombok.Data;
import java.util.Map;

/**
 * 通信配置基类
 */
@Data
public class CommunicationConfig {
    private String name;
    private String description;
    private String ecuIp;
    private int port;
    private String protocolType;
    private Map<String, Object> protocolParams;
    private int messagePeriod;
    private String triggerType;
    private String serializationType;
    private Map<String, Object> additionalParams;

    /**
     * 获取协议参数
     */
    @SuppressWarnings("unchecked")
    public <T> T getProtocolParam(String key) {
        if (protocolParams != null) {
            return (T) protocolParams.get(key);
        }
        return null;
    }
}