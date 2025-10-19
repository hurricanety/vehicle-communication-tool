package com.vehicle.communication.message;

import com.vehicle.communication.protocol.ProtocolHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * 高级消息路由引擎
 * 支持基于多条件的智能路由、协议转换、负载均衡和故障转移
 */
@Component("advancedMessageRouter")
public class AdvancedMessageRouter {
    private static final Logger logger = LoggerFactory.getLogger(AdvancedMessageRouter.class);
    
    private final Map<String, ProtocolHandler> protocolHandlers;
    private final MessageQueue inboundQueue;
    private final MessageQueue outboundQueue;
    private final ExecutorService inboundExecutor;
    private final ExecutorService outboundExecutor;
    private final ExecutorService routingExecutor;
    private final AtomicInteger threadCounter = new AtomicInteger(0);
    private boolean running = false;
    
    // 路由规则配置
    private final List<RoutingRule> routingRules = new CopyOnWriteArrayList<>();
    // 协议映射表（用于协议转换）
    private final Map<String, String> protocolMappings = new ConcurrentHashMap<>();
    // 服务注册中心
    private final Map<ServiceKey, List<String>> serviceRegistry = new ConcurrentHashMap<>();
    // 故障转移配置
    private final Map<String, List<String>> failoverConfig = new ConcurrentHashMap<>();
    // 负载均衡状态
    private final Map<String, AtomicInteger> loadBalancingCounters = new ConcurrentHashMap<>();

    @Autowired
    public AdvancedMessageRouter(Map<String, ProtocolHandler> protocolHandlers) {
        this.protocolHandlers = protocolHandlers;
        this.inboundQueue = new BlockingMessageQueue(new LinkedBlockingQueue<>(10000));
        this.outboundQueue = new BlockingMessageQueue(new LinkedBlockingQueue<>(10000));
        
        // 创建线程池
        this.inboundExecutor = new ThreadPoolExecutor(
                4, 8, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1000),
                r -> new Thread(r, "advanced-inbound-" + threadCounter.incrementAndGet()),
                new ThreadPoolExecutor.CallerRunsPolicy());
        
        this.outboundExecutor = new ThreadPoolExecutor(
                4, 8, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1000),
                r -> new Thread(r, "advanced-outbound-" + threadCounter.incrementAndGet()),
                new ThreadPoolExecutor.CallerRunsPolicy());
        
        this.routingExecutor = new ThreadPoolExecutor(
                2, 4, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(500),
                r -> new Thread(r, "advanced-routing-" + threadCounter.incrementAndGet()),
                new ThreadPoolExecutor.CallerRunsPolicy());
        
        // 初始化默认路由规则
        initializeDefaultRules();
    }
    
    private void initializeDefaultRules() {
        // 添加基于协议类型的默认路由规则
        addRoutingRule(new RoutingRule("DefaultProtocolRule", 
                message -> true, 
                message -> Collections.singletonList(message.getProtocolType())));
        
        // 添加DoIP诊断消息的特定路由规则
        addRoutingRule(new RoutingRule("DoIpDiagnosticRule",
                message -> "DO_IP".equals(message.getProtocolType()) && message.getServiceId() == 0x8001,
                message -> {
                    // 诊断消息优先使用DoIP，也可以回退到其他支持诊断的协议
                    List<String> protocols = new ArrayList<>();
                    protocols.add("DO_IP");
                    if (protocolHandlers.containsKey("SOME_IP")) {
                        protocols.add("SOME_IP");
                    }
                    return protocols;
                }));
        
        // 添加TSN时间敏感消息的特定路由规则
        addRoutingRule(new RoutingRule("TsnTimeSensitiveRule",
                message -> message.getProtocolParam("timeSensitive", Boolean.class, false),
                message -> Collections.singletonList("TSN")));
        
        // 配置故障转移
        configureFailover();
    }
    
    private void configureFailover() {
        // 配置协议故障转移链
        List<String> highPriorityChain = Arrays.asList("TSN", "DO_IP", "SOME_IP", "DDS");
        failoverConfig.put("HIGH_PRIORITY", highPriorityChain);
        
        List<String> diagnosticChain = Arrays.asList("DO_IP", "SOME_IP", "DDS");
        failoverConfig.put("DIAGNOSTIC", diagnosticChain);
    }
    
    /**
     * 添加路由规则
     */
    public void addRoutingRule(RoutingRule rule) {
        routingRules.add(rule);
        logger.info("Added routing rule: {}", rule.getName());
    }
    
    /**
     * 注册服务端点
     */
    public void registerServiceEndpoint(String serviceId, int instanceId, String protocolType) {
        ServiceKey key = new ServiceKey(serviceId, instanceId);
        serviceRegistry.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>()).add(protocolType);
        logger.info("Registered service endpoint: {}:{} for protocol {}", serviceId, instanceId, protocolType);
    }
    
    /**
     * 启动消息路由引擎
     */
    public synchronized void start() {
        if (running) {
            logger.warn("Advanced message router is already running");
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
        logger.info("Advanced message router started successfully with {} protocol handlers", protocolHandlers.size());
    }

    /**
     * 停止消息路由引擎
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
        routingExecutor.shutdown();
        
        try {
            inboundExecutor.awaitTermination(5, TimeUnit.SECONDS);
            outboundExecutor.awaitTermination(5, TimeUnit.SECONDS);
            routingExecutor.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            logger.warn("Interrupted while waiting for thread pools to terminate");
        }
        
        running = false;
        logger.info("Advanced message router stopped");
    }

    /**
     * 发送消息
     */
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        
        try {
            // 预处理消息，可能进行协议转换或路由优化
            Message processedMessage = preprocessMessage(message);
            
            outboundQueue.enqueue(processedMessage);
            future.complete(processedMessage);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.completeExceptionally(e);
        } catch (Exception e) {
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    /**
     * 预处理消息，应用路由规则和协议转换
     */
    private Message preprocessMessage(Message message) {
        // 应用路由规则确定目标协议
        List<String> targetProtocols = determineTargetProtocols(message);
        
        if (!targetProtocols.isEmpty() && !targetProtocols.contains(message.getProtocolType())) {
            // 需要进行协议转换
            String targetProtocol = selectBestProtocol(targetProtocols);
            message = convertProtocol(message, targetProtocol);
        }
        
        return message;
    }
    
    /**
     * 根据路由规则确定目标协议
     */
    private List<String> determineTargetProtocols(Message message) {
        for (RoutingRule rule : routingRules) {
            if (rule.getCondition().test(message)) {
                List<String> protocols = rule.getProtocolSelector().apply(message);
                if (!protocols.isEmpty()) {
                    return protocols;
                }
            }
        }
        
        // 默认返回原协议
        return Collections.singletonList(message.getProtocolType());
    }
    
    /**
     * 选择最佳协议（考虑负载均衡）
     */
    private String selectBestProtocol(List<String> protocols) {
        // 过滤出可用的协议
        List<String> availableProtocols = protocols.stream()
                .filter(protocol -> protocolHandlers.containsKey(protocol) && protocolHandlers.get(protocol).isConnected())
                .toList();
        
        if (availableProtocols.isEmpty()) {
            // 如果没有可用协议，尝试使用故障转移链
            return getFailoverProtocol(protocols.get(0));
        }
        
        // 使用轮询负载均衡
        if (availableProtocols.size() > 1) {
            String protocolGroup = String.join(":", availableProtocols);
            int counter = loadBalancingCounters.computeIfAbsent(protocolGroup, k -> new AtomicInteger(0)).incrementAndGet();
            return availableProtocols.get(Math.abs(counter) % availableProtocols.size());
        }
        
        return availableProtocols.get(0);
    }
    
    /**
     * 获取故障转移协议
     */
    private String getFailoverProtocol(String originalProtocol) {
        // 尝试查找合适的故障转移链
        for (Map.Entry<String, List<String>> entry : failoverConfig.entrySet()) {
            List<String> chain = entry.getValue();
            int index = chain.indexOf(originalProtocol);
            if (index >= 0 && index < chain.size() - 1) {
                // 查找链中下一个可用的协议
                for (int i = index + 1; i < chain.size(); i++) {
                    String fallbackProtocol = chain.get(i);
                    if (protocolHandlers.containsKey(fallbackProtocol) && protocolHandlers.get(fallbackProtocol).isConnected()) {
                        logger.warn("Failing over from {} to {}", originalProtocol, fallbackProtocol);
                        return fallbackProtocol;
                    }
                }
            }
        }
        
        // 如果没有找到合适的故障转移协议，返回原协议
        return originalProtocol;
    }
    
    /**
     * 协议转换（简化版，实际应根据协议规范进行复杂转换）
     */
    private Message convertProtocol(Message message, String targetProtocol) {
        logger.info("Converting message from {} to {}", message.getProtocolType(), targetProtocol);
        
        // 创建新消息，保留核心内容
        Message converted = new Message();
        converted.setMessageId(message.getMessageId());
        converted.setTimestamp(message.getTimestamp());
        converted.setSource(message.getSource());
        converted.setDestination(message.getDestination());
        converted.setServiceId(message.getServiceId());
        converted.setInstanceId(message.getInstanceId());
        converted.setMethodId(message.getMethodId());
        converted.setPayload(message.getPayload());
        converted.setType(message.getType());
        converted.setCorrelationId(message.getCorrelationId());
        converted.setProtocolType(targetProtocol);
        
        // 复制所有协议参数
        if (message.getProtocolParams() != null) {
            message.getProtocolParams().forEach(converted::setProtocolParam);
        }
        
        return converted;
    }
    
    /**
     * 处理入站消息
     */
    private void processInboundMessages() {
        while (running) {
            try {
                Message message = inboundQueue.dequeue(1, TimeUnit.SECONDS);
                if (message != null) {
                    routingExecutor.submit(() -> handleInboundMessage(message));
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
                    routingExecutor.submit(() -> handleOutboundMessage(message));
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
            logger.debug("Processing inbound message: {}", message.getMessageId());
            message.setDirection(Message.MessageDirection.INBOUND);
            message.setStatus(Message.MessageStatus.RECEIVED);
            
            // 记录消息日志
            logMessage(message);
            
            // 应用智能路由
            List<String> targetProtocols = determineTargetProtocols(message);
            String targetProtocol = selectBestProtocol(targetProtocols);
            
            ProtocolHandler handler = protocolHandlers.get(targetProtocol);
            if (handler != null) {
                // 如果协议发生变化，进行转换
                if (!targetProtocol.equals(message.getProtocolType())) {
                    message = convertProtocol(message, targetProtocol);
                }
                
                handler.receiveMessage(message);
            } else {
                logger.warn("No protocol handler found for: {}", targetProtocol);
            }
            
            message.setStatus(Message.MessageStatus.PROCESSED);
        } catch (Exception e) {
            logger.error("Error handling inbound message", e);
            message.setStatus(Message.MessageStatus.ERROR);
        }
    }

    /**
     * 处理出站消息
     */
    private void handleOutboundMessage(Message message) {
        try {
            logger.debug("Processing outbound message: {}", message.getMessageId());
            message.setDirection(Message.MessageDirection.OUTBOUND);
            
            // 记录消息日志
            logMessage(message);
            
            // 应用智能路由
            List<String> targetProtocols = determineTargetProtocols(message);
            String targetProtocol = selectBestProtocol(targetProtocols);
            
            ProtocolHandler handler = protocolHandlers.get(targetProtocol);
            if (handler != null) {
                // 如果协议发生变化，进行转换
                if (!targetProtocol.equals(message.getProtocolType())) {
                    message = convertProtocol(message, targetProtocol);
                }
                
                handler.sendMessage(message);
                message.setStatus(Message.MessageStatus.SENT);
            } else {
                logger.warn("No protocol handler found for: {}", targetProtocol);
                message.setStatus(Message.MessageStatus.ERROR);
            }
        } catch (Exception e) {
            logger.error("Error handling outbound message", e);
            message.setStatus(Message.MessageStatus.ERROR);
        }
    }

    /**
     * 记录消息日志
     */
    private void logMessage(Message message) {
        // 这里可以实现消息日志的持久化存储
        logger.info("Message {}: {} {} -> {} Status: {}, Protocol: {}",
                message.getMessageId(),
                message.getDirection(),
                message.getSource(),
                message.getDestination(),
                message.getStatus(),
                message.getProtocolType());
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
     * 获取路由统计信息
     */
    public Map<String, Object> getRoutingStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("activeRules", routingRules.size());
        stats.put("registeredServices", serviceRegistry.size());
        stats.put("availableProtocols", protocolHandlers.values().stream()
                .filter(ProtocolHandler::isConnected)
                .map(ProtocolHandler::getProtocolType)
                .toList());
        return stats;
    }

    /**
     * 是否正在运行
     */
    public boolean isRunning() {
        return running;
    }
    
    /**
     * 路由规则接口
     */
    public static class RoutingRule {
        private final String name;
        private final Predicate<Message> condition;
        private final java.util.function.Function<Message, List<String>> protocolSelector;
        
        public RoutingRule(String name, Predicate<Message> condition, 
                          java.util.function.Function<Message, List<String>> protocolSelector) {
            this.name = name;
            this.condition = condition;
            this.protocolSelector = protocolSelector;
        }
        
        public String getName() { return name; }
        public Predicate<Message> getCondition() { return condition; }
        public java.util.function.Function<Message, List<String>> getProtocolSelector() { return protocolSelector; }
    }
    
    /**
     * 服务键类，用于服务注册中心
     */
    private static class ServiceKey {
        private final String serviceId;
        private final int instanceId;
        
        public ServiceKey(String serviceId, int instanceId) {
            this.serviceId = serviceId;
            this.instanceId = instanceId;
        }
        
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ServiceKey that = (ServiceKey) o;
            return instanceId == that.instanceId && Objects.equals(serviceId, that.serviceId);
        }
        
        @Override
        public int hashCode() {
            return Objects.hash(serviceId, instanceId);
        }
    }
}