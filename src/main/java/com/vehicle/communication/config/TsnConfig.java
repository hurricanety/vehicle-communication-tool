package com.vehicle.communication.config;

import lombok.Data;

/**
 * TSN协议配置类
 */
@Data
public class TsnConfig extends CommunicationConfig {
    // TSN特有配置项
    private String streamId;
    private int priority;
    private long deadline;
    private String timeSynchronizationType;
    private int bandwidthReservation;
    private boolean useVlan;
    private int vlanId;
    
    public TsnConfig() {
        setProtocolType("TSN");
        setPort(47808); // IEEE 802.1AS-Rev默认端口
        setPriority(7); // 最高优先级
        setTimeSynchronizationType("PTP");
        setBandwidthReservation(1024); // KB/s
        setUseVlan(false);
        setVlanId(4095);
    }
}