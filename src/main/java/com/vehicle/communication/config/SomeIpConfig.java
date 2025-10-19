package com.vehicle.communication.config;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * SOME/IP 协议配置类
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SomeIpConfig extends CommunicationConfig {
    private long serviceId;
    private long instanceId;
    private long methodId;
    private long eventGroupId;
    private int majorVersion;
    private int minorVersion;
    private boolean useTcp;
    private int requestTimeout;
    
    public SomeIpConfig() {
        setProtocolType("SOME_IP");
    }
}