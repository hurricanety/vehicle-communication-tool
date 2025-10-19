package com.vehicle.communication.config;

import com.vehicle.communication.message.AdvancedMessageRouter;
import com.vehicle.communication.message.Message;
import com.vehicle.communication.protocol.ProtocolHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Configuration;

import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 路由配置类
 * 用于配置高级消息路由引擎的路由规则、服务映射和故障转移策略
 */
@Configuration
public class RoutingConfig implements ApplicationRunner {
    
    @Autowired
    private AdvancedMessageRouter advancedMessageRouter;
    
    @Autowired
    private Map<String, ProtocolHandler> protocolHandlers;
    
    @Override
    public void run(ApplicationArguments args) throws Exception {
        // 配置路由规则
        configureRoutingRules();
        
        // 配置服务端点
        registerServiceEndpoints();
        
        // 启动高级消息路由器
        advancedMessageRouter.start();
    }
    
    /**
     * 配置详细的路由规则
     */
    private void configureRoutingRules() {
        // 1. 诊断消息路由规则
        addDiagnosticMessageRule();
        
        // 2. 时间敏感消息路由规则
        addTimeSensitiveMessageRule();
        
        // 3. 事件消息路由规则
        addEventMessageRule();
        
        // 4. 大容量数据传输路由规则
        addLargeDataTransferRule();
        
        // 5. 安全关键消息路由规则
        addSafetyCriticalRule();
        
        // 6. 基于优先级的路由规则
        addPriorityBasedRule();
        
        // 7. 网络状况感知路由规则
        addNetworkAwareRule();
        
        // 8. 协议特性匹配路由规则
        addProtocolFeatureMatchingRule();
    }
    
    /**
     * 添加诊断消息路由规则
     */
    private void addDiagnosticMessageRule() {
        // 根据诊断会话类型和服务ID确定路由
        Predicate<Message> condition = message -> 
            ("DO_IP".equals(message.getProtocolType()) || message.getServiceId() == 0x8001 || 
             message.getServiceId() == 0x1001 || message.getServiceId() == 0x22 || 
             message.getProtocolParam("diagnosticSession", Boolean.class, false));
        
        Function<Message, List<String>> selector = message -> {
            List<String> protocols = new ArrayList<>();
            
            // 高优先级诊断优先使用DoIP
            if (protocolHandlers.containsKey("doIp")) {
                protocols.add("DO_IP");
            }
            
            // 备选方案：SOME/IP和DDS
            if (protocolHandlers.containsKey("someIp")) {
                protocols.add("SOME_IP");
            }
            
            if (protocolHandlers.containsKey("dds")) {
                protocols.add("DDS");
            }
            
            return protocols;
        };
        
        advancedMessageRouter.addRoutingRule(
            new AdvancedMessageRouter.RoutingRule("DiagnosticMessageRule", condition, selector));
    }
    
    /**
     * 添加时间敏感消息路由规则
     */
    private void addTimeSensitiveMessageRule() {
        // 时间敏感消息优先使用TSN
        Predicate<Message> condition = message -> 
            message.getProtocolParam("timeSensitive", Boolean.class, false) ||
            message.getProtocolParam("deadline", Long.class, 0L) > 0 ||
            (message.getServiceId() >= 0x3000 && message.getServiceId() <= 0x3FFF);
        
        Function<Message, List<String>> selector = message -> {
            List<String> protocols = new ArrayList<>();
            
            // 优先使用TSN
            if (protocolHandlers.containsKey("tsn")) {
                protocols.add("TSN");
            }
            
            // 备选方案：如果没有TSN，使用低延迟的SOME/IP
            if (protocolHandlers.containsKey("someIp")) {
                protocols.add("SOME_IP");
            }
            
            return protocols;
        };
        
        advancedMessageRouter.addRoutingRule(
            new AdvancedMessageRouter.RoutingRule("TimeSensitiveMessageRule", condition, selector));
    }
    
    /**
     * 添加事件消息路由规则
     */
    private void addEventMessageRule() {
        // 事件消息使用支持发布/订阅模式的协议
        Predicate<Message> condition = message -> 
            Message.MessageType.EVENT.equals(message.getType()) ||
            message.getProtocolParam("event", Boolean.class, false) ||
            message.getMethodId() >= 0x8000;
        
        Function<Message, List<String>> selector = message -> {
            List<String> protocols = new ArrayList<>();
            
            // DDS最适合事件分发
            if (protocolHandlers.containsKey("dds")) {
                protocols.add("DDS");
            }
            
            // 备选：SOME/IP事件组
            if (protocolHandlers.containsKey("someIp")) {
                protocols.add("SOME_IP");
            }
            
            return protocols;
        };
        
        advancedMessageRouter.addRoutingRule(
            new AdvancedMessageRouter.RoutingRule("EventMessageRule", condition, selector));
    }
    
    /**
     * 添加大容量数据传输路由规则
     */
    private void addLargeDataTransferRule() {
        // 大容量数据优先使用支持分段传输的协议
        Predicate<Message> condition = message -> 
            message.getPayload() != null && message.getPayload().length > 1024 ||
            message.getProtocolParam("largeData", Boolean.class, false) ||
            message.getServiceId() == 0x4001;
        
        Function<Message, List<String>> selector = message -> {
            List<String> protocols = new ArrayList<>();
            
            // DoIP支持大容量数据传输
            if (protocolHandlers.containsKey("doIp")) {
                protocols.add("DO_IP");
            }
            
            // 备选方案
            if (protocolHandlers.containsKey("someIp")) {
                protocols.add("SOME_IP");
            }
            
            return protocols;
        };
        
        advancedMessageRouter.addRoutingRule(
            new AdvancedMessageRouter.RoutingRule("LargeDataTransferRule", condition, selector));
    }
    
    /**
     * 添加安全关键消息路由规则
     */
    private void addSafetyCriticalRule() {
        // 安全关键消息使用高可靠性协议
        Predicate<Message> condition = message -> 
            message.getProtocolParam("safetyCritical", Boolean.class, false) ||
            (message.getServiceId() >= 0x2000 && message.getServiceId() <= 0x2FFF);
        
        Function<Message, List<String>> selector = message -> {
            List<String> protocols = new ArrayList<>();
            
            // 安全关键消息的冗余传输
            if (protocolHandlers.containsKey("tsn")) {
                protocols.add("TSN");
            }
            if (protocolHandlers.containsKey("doIp")) {
                protocols.add("DO_IP");
            }
            if (protocolHandlers.containsKey("someIp")) {
                protocols.add("SOME_IP");
            }
            
            return protocols;
        };
        
        advancedMessageRouter.addRoutingRule(
            new AdvancedMessageRouter.RoutingRule("SafetyCriticalRule", condition, selector));
    }
    
    /**
     * 添加基于优先级的路由规则
     */
    private void addPriorityBasedRule() {
        // 根据消息优先级确定路由
        Predicate<Message> condition = message -> 
            message.getProtocolParam("priority", Integer.class, 0) > 0;
        
        Function<Message, List<String>> selector = message -> {
            int priority = message.getProtocolParam("priority", Integer.class, 0);
            List<String> protocols = new ArrayList<>();
            
            // 高优先级消息
            if (priority >= 7) {
                if (protocolHandlers.containsKey("tsn")) protocols.add("TSN");
                if (protocolHandlers.containsKey("doIp")) protocols.add("DO_IP");
            }
            // 中优先级消息
            else if (priority >= 4) {
                if (protocolHandlers.containsKey("someIp")) protocols.add("SOME_IP");
                if (protocolHandlers.containsKey("tsn")) protocols.add("TSN");
            }
            // 低优先级消息
            else {
                if (protocolHandlers.containsKey("dds")) protocols.add("DDS");
                if (protocolHandlers.containsKey("someIp")) protocols.add("SOME_IP");
            }
            
            return protocols;
        };
        
        advancedMessageRouter.addRoutingRule(
            new AdvancedMessageRouter.RoutingRule("PriorityBasedRule", condition, selector));
    }
    
    /**
     * 添加网络状况感知路由规则
     */
    private void addNetworkAwareRule() {
        // 根据网络状况动态选择协议
        Predicate<Message> condition = message -> 
            message.getProtocolParam("networkAware", Boolean.class, false);
        
        Function<Message, List<String>> selector = message -> {
            List<String> protocols = new ArrayList<>();
            
            // 模拟网络状况检测（实际应集成网络监控模块）
            // 这里简单演示，实际应根据网络负载、延迟、丢包率等指标动态选择
            
            // 假设检测到网络负载低
            boolean lowNetworkLoad = true;
            
            if (lowNetworkLoad) {
                // 网络负载低时可以使用更复杂的协议
                if (protocolHandlers.containsKey("tsn")) protocols.add("TSN");
                if (protocolHandlers.containsKey("doIp")) protocols.add("DO_IP");
            } else {
                // 网络负载高时使用更轻量级的协议
                if (protocolHandlers.containsKey("someIp")) protocols.add("SOME_IP");
                if (protocolHandlers.containsKey("dds")) protocols.add("DDS");
            }
            
            return protocols;
        };
        
        advancedMessageRouter.addRoutingRule(
            new AdvancedMessageRouter.RoutingRule("NetworkAwareRule", condition, selector));
    }
    
    /**
     * 添加协议特性匹配路由规则
     */
    private void addProtocolFeatureMatchingRule() {
        // 根据消息需要的特性选择协议
        Predicate<Message> condition = message -> 
            message.getProtocolParam("requiredFeatures", List.class, null) != null;
        
        Function<Message, List<String>> selector = message -> {
            List<String> requiredFeatures = message.getProtocolParam("requiredFeatures", List.class, Collections.emptyList());
            List<String> protocols = new ArrayList<>();
            
            // 检查每个协议是否支持所需特性
            if (protocolHandlers.containsKey("tsn")) {
                ProtocolHandler tsnHandler = protocolHandlers.get("tsn");
                if (supportsFeatures(tsnHandler, requiredFeatures)) {
                    protocols.add("TSN");
                }
            }
            
            if (protocolHandlers.containsKey("doIp")) {
                ProtocolHandler doIpHandler = protocolHandlers.get("doIp");
                if (supportsFeatures(doIpHandler, requiredFeatures)) {
                    protocols.add("DO_IP");
                }
            }
            
            if (protocolHandlers.containsKey("someIp")) {
                ProtocolHandler someIpHandler = protocolHandlers.get("someIp");
                if (supportsFeatures(someIpHandler, requiredFeatures)) {
                    protocols.add("SOME_IP");
                }
            }
            
            if (protocolHandlers.containsKey("dds")) {
                ProtocolHandler ddsHandler = protocolHandlers.get("dds");
                if (supportsFeatures(ddsHandler, requiredFeatures)) {
                    protocols.add("DDS");
                }
            }
            
            return protocols;
        };
        
        advancedMessageRouter.addRoutingRule(
            new AdvancedMessageRouter.RoutingRule("ProtocolFeatureMatchingRule", condition, selector));
    }
    
    /**
     * 检查协议处理器是否支持所需特性
     */
    private boolean supportsFeatures(ProtocolHandler handler, List<String> requiredFeatures) {
        // 这里简化实现，实际应根据协议处理器的特性集进行匹配
        if (requiredFeatures.isEmpty()) {
            return true;
        }
        
        String protocolType = handler.getProtocolType();
        
        for (String feature : requiredFeatures) {
            switch (feature.toLowerCase()) {
                case "realtime":
                    if (!"TSN".equals(protocolType) && !"SOME_IP".equals(protocolType)) {
                        return false;
                    }
                    break;
                case "reliability":
                    if (!"DO_IP".equals(protocolType) && !"TSN".equals(protocolType)) {
                        return false;
                    }
                    break;
                case "publish_subscribe":
                    if (!"DDS".equals(protocolType) && !"SOME_IP".equals(protocolType)) {
                        return false;
                    }
                    break;
                case "large_data":
                    if (!"DO_IP".equals(protocolType)) {
                        return false;
                    }
                    break;
                case "diagnostics":
                    if (!"DO_IP".equals(protocolType)) {
                        return false;
                    }
                    break;
            }
        }
        
        return true;
    }
    
    /**
     * 注册服务端点
     */
    private void registerServiceEndpoints() {
        // 诊断服务端点
        advancedMessageRouter.registerServiceEndpoint("DiagSessionControl", 0x01, "DO_IP");
        advancedMessageRouter.registerServiceEndpoint("DiagSessionControl", 0x01, "SOME_IP");
        
        // 动力系统服务
        advancedMessageRouter.registerServiceEndpoint("EngineControl", 0x01, "TSN");
        advancedMessageRouter.registerServiceEndpoint("EngineControl", 0x01, "SOME_IP");
        
        // 事件分发服务
        advancedMessageRouter.registerServiceEndpoint("EventDispatcher", 0x01, "DDS");
        advancedMessageRouter.registerServiceEndpoint("EventDispatcher", 0x01, "SOME_IP");
        
        // 车辆状态服务
        advancedMessageRouter.registerServiceEndpoint("VehicleStatus", 0x01, "TSN");
        advancedMessageRouter.registerServiceEndpoint("VehicleStatus", 0x01, "DDS");
        
        // 固件更新服务
        advancedMessageRouter.registerServiceEndpoint("FirmwareUpdate", 0x01, "DO_IP");
        
        // 安全监控服务
        advancedMessageRouter.registerServiceEndpoint("SecurityMonitor", 0x01, "TSN");
        advancedMessageRouter.registerServiceEndpoint("SecurityMonitor", 0x01, "DO_IP");
    }
}