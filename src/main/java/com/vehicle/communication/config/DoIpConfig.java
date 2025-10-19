package com.vehicle.communication.config;

import lombok.Data;

/**
 * DoIP协议配置类
 */
@Data
public class DoIpConfig extends CommunicationConfig {
    // DoIP特有配置项
    private String sourceAddress;
    private String targetAddress;
    private boolean useTcpConnection;
    private int aliveCheckInterval;
    private int maxRetryCount;
    private int sessionTimeout;
    
    public DoIpConfig() {
        setProtocolType("DO_IP");
        setPort(13400); // DoIP默认端口
        setUseTcpConnection(true);
        setAliveCheckInterval(5000);
        setMaxRetryCount(3);
        setSessionTimeout(30000);
    }
}