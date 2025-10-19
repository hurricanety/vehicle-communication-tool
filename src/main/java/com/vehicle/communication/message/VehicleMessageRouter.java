package com.vehicle.communication.message;

import com.vehicle.communication.protocol.ProtocolHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 车载以太网通信专用消息路由器
 * 基于车载通信协议标准实现特定消息类型对应特定协议的路由逻辑
 */
@Component("vehicleMessageRouter")
public class VehicleMessageRouter {
    private static final Logger logger = LoggerFactory.getLogger(VehicleMessageRouter.class);
    
    private final Map<String, ProtocolHandler> protocolHandlers;
    private final MessageQueue inboundQueue;
    private final MessageQueue outboundQueue;
    private final ExecutorService inboundExecutor;
    private final ExecutorService outboundExecutor;
    private final AtomicInteger threadCounter = new AtomicInteger(0);
    private boolean running = false;
    
    // 车载通信协议标准服务ID映射
    private final Map<Long, VehicleServiceInfo> serviceRegistry = new ConcurrentHashMap<>();
    // 消息类型到协议的映射规则
    private final Map<VehicleMessageType, String> messageTypeProtocolMapping = new HashMap<>();
    // 协议优先级配置
    private final Map<String, Integer> protocolPriority = new HashMap<>();
    
    @Autowired
    public VehicleMessageRouter(Map<String, ProtocolHandler> protocolHandlers) {
        this.protocolHandlers = protocolHandlers;
        this.inboundQueue = new BlockingMessageQueue(new LinkedBlockingQueue<>(10000));
        this.outboundQueue = new BlockingMessageQueue(new LinkedBlockingQueue<>(10000));
        
        // 创建线程池
        this.inboundExecutor = new ThreadPoolExecutor(
                4, 8, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1000),
                r -> new Thread(r, "vehicle-inbound-" + threadCounter.incrementAndGet()),
                new ThreadPoolExecutor.CallerRunsPolicy());
        
        this.outboundExecutor = new ThreadPoolExecutor(
                4, 8, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1000),
                r -> new Thread(r, "vehicle-outbound-" + threadCounter.incrementAndGet()),
                new ThreadPoolExecutor.CallerRunsPolicy());
        
        // 初始化车载通信协议标准映射
        initializeVehicleProtocolMappings();
    }
    
    /**
     * 初始化车载通信协议标准映射
     */
    private void initializeVehicleProtocolMappings() {
        // 1. 诊断服务 - 使用DoIP协议
        registerVehicleService(0x10, "诊断会话控制", "DO_IP", VehicleMessageType.DIAGNOSTIC, 1);
        registerVehicleService(0x11, "ECU复位", "DO_IP", VehicleMessageType.DIAGNOSTIC, 1);
        registerVehicleService(0x22, "读取数据标识符", "DO_IP", VehicleMessageType.DIAGNOSTIC, 1);
        registerVehicleService(0x2E, "写入数据标识符", "DO_IP", VehicleMessageType.DIAGNOSTIC, 1);
        registerVehicleService(0x27, "安全访问", "DO_IP", VehicleMessageType.DIAGNOSTIC, 1);
        
        // 2. 车辆状态服务 - 使用SOME/IP协议
        registerVehicleService(0x1001, "车辆速度", "SOME_IP", VehicleMessageType.VEHICLE_STATUS, 2);
        registerVehicleService(0x1002, "发动机转速", "SOME_IP", VehicleMessageType.VEHICLE_STATUS, 2);
        registerVehicleService(0x1003, "燃油液位", "SOME_IP", VehicleMessageType.VEHICLE_STATUS, 2);
        registerVehicleService(0x1004, "发动机温度", "SOME_IP", VehicleMessageType.VEHICLE_STATUS, 2);
        registerVehicleService(0x1005, "电池状态", "SOME_IP", VehicleMessageType.VEHICLE_STATUS, 2);
        
        // 3. 自动驾驶服务 - 使用DDS协议
        registerVehicleService(0x2001, "激光雷达数据", "DDS", VehicleMessageType.AUTONOMOUS_DRIVING, 3);
        registerVehicleService(0x2002, "摄像头数据", "DDS", VehicleMessageType.AUTONOMOUS_DRIVING, 3);
        registerVehicleService(0x2003, "雷达数据", "DDS", VehicleMessageType.AUTONOMOUS_DRIVING, 3);
        registerVehicleService(0x2004, "路径规划", "DDS", VehicleMessageType.AUTONOMOUS_DRIVING, 3);
        registerVehicleService(0x2005, "决策控制", "DDS", VehicleMessageType.AUTONOMOUS_DRIVING, 3);
        
        // 4. 时间敏感服务 - 使用TSN协议
        registerVehicleService(0x3001, "紧急制动", "TSN", VehicleMessageType.SAFETY_CRITICAL, 1);
        registerVehicleService(0x3002, "转向控制", "TSN", VehicleMessageType.SAFETY_CRITICAL, 1);
        registerVehicleService(0x3003, "碰撞预警", "TSN", VehicleMessageType.SAFETY_CRITICAL, 1);
        registerVehicleService(0x3004, "车道保持", "TSN", VehicleMessageType.SAFETY_CRITICAL, 1);
        
        // 5. OTA升级服务 - 使用SOME/IP协议（支持大文件传输）
        registerVehicleService(0x4001, "固件版本查询", "SOME_IP", VehicleMessageType.OTA_UPDATE, 2);
        registerVehicleService(0x4002, "固件下载", "SOME_IP", VehicleMessageType.OTA_UPDATE, 2);
        registerVehicleService(0x4003, "固件安装", "SOME_IP", VehicleMessageType.OTA_UPDATE, 2);
        registerVehicleService(0x4004, "固件验证", "SOME_IP", VehicleMessageType.OTA_UPDATE, 2);
        registerVehicleService(0x4005, "固件激活", "SOME_IP", VehicleMessageType.OTA_UPDATE, 2);
        
        // 6. 信息娱乐服务 - 使用DDS协议
        registerVehicleService(0x5001, "媒体播放", "DDS", VehicleMessageType.INFOTAINMENT, 3);
        registerVehicleService(0x5002, "导航服务", "DDS", VehicleMessageType.INFOTAINMENT, 3);
        registerVehicleService(0x5003, "语音识别", "DDS", VehicleMessageType.INFOTAINMENT, 3);
        
        // 设置协议优先级
        protocolPriority.put("TSN", 1);      // 最高优先级 - 安全关键
        protocolPriority.put("DO_IP", 2);     // 高优先级 - 诊断
        protocolPriority.put("SOME_IP", 3);   // 中优先级 - 车辆状态和OTA
        protocolPriority.put("DDS", 4);       // 低优先级 - 自动驾驶和信息娱乐
        
        logger.info("Initialized vehicle protocol mappings with {} services", serviceRegistry.size());
    }
    
    /**
     * 注册车载服务
     */
    private void registerVehicleService(long serviceId, String serviceName, String protocol, 
                                      VehicleMessageType messageType, int priority) {
        VehicleServiceInfo serviceInfo = new VehicleServiceInfo(serviceId, serviceName, protocol, messageType, priority);
        serviceRegistry.put(serviceId, serviceInfo);
        
        // 更新消息类型到协议的映射
        messageTypeProtocolMapping.put(messageType, protocol);
    }
    
    /**
     * 启动车载消息路由器
     */
    public synchronized void start() {
        if (running) {
            logger.warn("Vehicle message router is already running");
            return;
        }

        // 启动协议处理器
        protocolHandlers.values().forEach(ProtocolHandler::start);
        
        // 启动入站消息处理线程
        for (int i = 0; i < 4; i++) {
            inboundExecutor.submit(this::processInboundMessages);
        }
        
        // 启动出站消息处理线程
        for (int i = 0; i < 4; i++) {
            outboundExecutor.submit(this::processOutboundMessages);
        }
        
        running = true;
        logger.info("Vehicle message router started successfully with {} protocol handlers", protocolHandlers.size());
    }

    /**
     * 停止车载消息路由器
     */
    public synchronized void stop() {
        if (!running) {
            return;
        }

        // 停止协议处理器
        protocolHandlers.values().forEach(ProtocolHandler::stop);
        
        // 关闭线程池
        inboundExecutor.shutdown();
        outboundExecutor.shutdown();
        
        try {
            inboundExecutor.awaitTermination(5, TimeUnit.SECONDS);
            outboundExecutor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            logger.warn("Interrupted while waiting for thread pools to terminate");
        }
        
        running = false;
        logger.info("Vehicle message router stopped");
    }

    /**
     * 发送消息 - 基于车载通信标准路由
     */
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        
        try {
            // 根据服务ID确定目标协议
            String targetProtocol = determineTargetProtocol(message);
            message.setProtocolType(targetProtocol);
            
            // 预处理消息
            preprocessVehicleMessage(message);
            
            outboundQueue.enqueue(message);
            future.complete(message);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.completeExceptionally(e);
        } catch (Exception e) {
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    /**
     * 根据服务ID确定目标协议
     */
    private String determineTargetProtocol(Message message) {
        long serviceId = message.getServiceId();
        
        // 查找服务注册信息
        VehicleServiceInfo serviceInfo = serviceRegistry.get(serviceId);
        if (serviceInfo != null) {
            logger.debug("Routing service {} ({}) to protocol {}", 
                        serviceId, serviceInfo.getServiceName(), serviceInfo.getProtocol());
            return serviceInfo.getProtocol();
        }
        
        // 如果没有找到具体服务，根据消息类型确定协议
        VehicleMessageType messageType = determineMessageType(message);
        String protocol = messageTypeProtocolMapping.get(messageType);
        
        if (protocol != null) {
            logger.debug("Routing message type {} to protocol {}", messageType, protocol);
            return protocol;
        }
        
        // 默认使用SOME/IP协议
        logger.warn("No specific protocol found for service {}, using default SOME_IP", serviceId);
        return "SOME_IP";
    }
    
    /**
     * 确定消息类型
     */
    private VehicleMessageType determineMessageType(Message message) {
        long serviceId = message.getServiceId();
        
        // 根据服务ID范围确定消息类型
        if (serviceId >= 0x10 && serviceId <= 0x3F) {
            return VehicleMessageType.DIAGNOSTIC;
        } else if (serviceId >= 0x1000 && serviceId <= 0x1FFF) {
            return VehicleMessageType.VEHICLE_STATUS;
        } else if (serviceId >= 0x2000 && serviceId <= 0x2FFF) {
            return VehicleMessageType.AUTONOMOUS_DRIVING;
        } else if (serviceId >= 0x3000 && serviceId <= 0x3FFF) {
            return VehicleMessageType.SAFETY_CRITICAL;
        } else if (serviceId >= 0x4000 && serviceId <= 0x4FFF) {
            return VehicleMessageType.OTA_UPDATE;
        } else if (serviceId >= 0x5000 && serviceId <= 0x5FFF) {
            return VehicleMessageType.INFOTAINMENT;
        }
        
        return VehicleMessageType.GENERAL;
    }
    
    /**
     * 预处理车载消息
     */
    private void preprocessVehicleMessage(Message message) {
        // 设置消息优先级
        VehicleServiceInfo serviceInfo = serviceRegistry.get(message.getServiceId());
        if (serviceInfo != null) {
            message.setProtocolParam("priority", String.valueOf(serviceInfo.getPriority()));
            message.setProtocolParam("messageType", serviceInfo.getMessageType().name());
        }
        
        // 设置时间戳
        if (message.getTimestamp() == null) {
            message.setTimestamp(LocalDateTime.now());
        }
        
        // 设置消息ID（如果未设置）
        if (message.getMessageId() == null || message.getMessageId().isEmpty()) {
            message.setMessageId(UUID.randomUUID().toString());
        }
    }
    
    /**
     * 处理入站消息
     */
    private void processInboundMessages() {
        while (running) {
            try {
                Message message = inboundQueue.dequeue(1, TimeUnit.SECONDS);
                if (message != null) {
                    handleInboundMessage(message);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                logger.error("Error processing inbound message queue", e);
            }
        }
    }

    /**
     * 处理出站消息
     */
    private void processOutboundMessages() {
        while (running) {
            try {
                Message message = outboundQueue.dequeue(1, TimeUnit.SECONDS);
                if (message != null) {
                    handleOutboundMessage(message);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                logger.error("Error processing outbound message queue", e);
            }
        }
    }

    /**
     * 处理入站消息
     */
    private void handleInboundMessage(Message message) {
        try {
            logger.debug("Processing inbound vehicle message: {}", message.getMessageId());
            message.setDirection(Message.MessageDirection.INBOUND);
            message.setStatus(Message.MessageStatus.RECEIVED);
            
            // 记录消息日志
            logVehicleMessage(message);
            
            // 根据协议类型路由到相应的处理器
            ProtocolHandler handler = protocolHandlers.get(message.getProtocolType());
            if (handler != null) {
                handler.receiveMessage(message);
            } else {
                logger.warn("No protocol handler found for: {}", message.getProtocolType());
            }
            
            message.setStatus(Message.MessageStatus.PROCESSED);
        } catch (Exception e) {
            logger.error("Error handling inbound vehicle message", e);
            message.setStatus(Message.MessageStatus.ERROR);
        }
    }

    /**
     * 处理出站消息
     */
    private void handleOutboundMessage(Message message) {
        try {
            logger.debug("Processing outbound vehicle message: {}", message.getMessageId());
            message.setDirection(Message.MessageDirection.OUTBOUND);
            
            // 记录消息日志
            logVehicleMessage(message);
            
            // 根据协议类型路由到相应的处理器
            ProtocolHandler handler = protocolHandlers.get(message.getProtocolType());
            if (handler != null) {
                handler.sendMessage(message);
                message.setStatus(Message.MessageStatus.SENT);
            } else {
                logger.warn("No protocol handler found for: {}", message.getProtocolType());
                message.setStatus(Message.MessageStatus.ERROR);
            }
        } catch (Exception e) {
            logger.error("Error handling outbound vehicle message", e);
            message.setStatus(Message.MessageStatus.ERROR);
        }
    }

    /**
     * 记录车载消息日志
     */
    private void logVehicleMessage(Message message) {
        VehicleServiceInfo serviceInfo = serviceRegistry.get(message.getServiceId());
        String serviceName = serviceInfo != null ? serviceInfo.getServiceName() : "Unknown";
        
        logger.info("Vehicle Message {}: {} {} -> {} Status: {}, Protocol: {}, Service: {} ({})",
                message.getMessageId(),
                message.getDirection(),
                message.getSource(),
                message.getDestination(),
                message.getStatus(),
                message.getProtocolType(),
                serviceName,
                message.getServiceId());
    }

    /**
     * 获取队列状态
     */
    public Map<String, Integer> getQueueStatus() {
        Map<String, Integer> status = new ConcurrentHashMap<>();
        status.put("inboundQueueSize", inboundQueue.size());
        status.put("outboundQueueSize", outboundQueue.size());
        return status;
    }
    
    /**
     * 获取服务注册信息
     */
    public Map<Long, VehicleServiceInfo> getServiceRegistry() {
        return new HashMap<>(serviceRegistry);
    }
    
    /**
     * 获取协议统计信息
     */
    public Map<String, Object> getProtocolStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("registeredServices", serviceRegistry.size());
        stats.put("availableProtocols", protocolHandlers.values().stream()
                .filter(ProtocolHandler::isConnected)
                .map(ProtocolHandler::getProtocolType)
                .collect(java.util.stream.Collectors.toList()));
        stats.put("messageTypeMappings", messageTypeProtocolMapping);
        return stats;
    }

    /**
     * 是否正在运行
     */
    public boolean isRunning() {
        return running;
    }
    
    /**
     * 车载消息类型枚举
     */
    public enum VehicleMessageType {
        DIAGNOSTIC,           // 诊断消息
        VEHICLE_STATUS,       // 车辆状态消息
        AUTONOMOUS_DRIVING,   // 自动驾驶消息
        SAFETY_CRITICAL,      // 安全关键消息
        OTA_UPDATE,          // OTA升级消息
        INFOTAINMENT,         // 信息娱乐消息
        GENERAL              // 通用消息
    }
    
    /**
     * 车载服务信息类
     */
    public static class VehicleServiceInfo {
        private final long serviceId;
        private final String serviceName;
        private final String protocol;
        private final VehicleMessageType messageType;
        private final int priority;
        
        public VehicleServiceInfo(long serviceId, String serviceName, String protocol, 
                                VehicleMessageType messageType, int priority) {
            this.serviceId = serviceId;
            this.serviceName = serviceName;
            this.protocol = protocol;
            this.messageType = messageType;
            this.priority = priority;
        }
        
        public long getServiceId() { return serviceId; }
        public String getServiceName() { return serviceName; }
        public String getProtocol() { return protocol; }
        public VehicleMessageType getMessageType() { return messageType; }
        public int getPriority() { return priority; }
    }
}
