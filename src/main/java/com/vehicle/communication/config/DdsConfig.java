package com.vehicle.communication.config;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * DDS 协议配置类
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class DdsConfig extends CommunicationConfig {
    private int domainId;
    private String topicName;
    private String reliability;
    private String durability;
    private int historyDepth;
    private int priority;
    private int deadlineQos;
    
    public DdsConfig() {
        setProtocolType("DDS");
    }
}