package com.vehicle.communication.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;

/**
 * 配置管理服务
 * 提供系统配置、协议配置和路由规则配置的集中管理
 */
@Service
@Slf4j
public class ConfigurationService {

    // 默认配置目录
    private static final String DEFAULT_CONFIG_DIR = "config";
    
    // 配置文件路径
    private static final String SYSTEM_CONFIG_FILE = "system_config.json";
    private static final String PROTOCOL_CONFIG_FILE = "protocol_config.json";
    private static final String ROUTING_CONFIG_FILE = "routing_config.json";
    
    // 配置存储
    private final Map<String, Object> systemConfig = new ConcurrentHashMap<>();
    private final Map<String, ProtocolConfig> protocolConfigs = new ConcurrentHashMap<>();
    private final List<RoutingRuleConfig> routingRules = new ArrayList<>();
    
    // 配置变更监听器
    private final Map<String, List<ConfigurationChangeListener>> listeners = new ConcurrentHashMap<>();
    
    // 读写锁，用于配置更新和读取
    private final ReentrantReadWriteLock configLock = new ReentrantReadWriteLock();
    
    // 配置缓存
    private final Map<String, Object> configCache = new ConcurrentHashMap<>();

    @Autowired
    public ConfigurationService() {
        // 初始化配置目录
        ensureConfigDirectoryExists();
    }

    @PostConstruct
    public void init() {
        loadAllConfigurations();
        log.info("Configuration service initialized successfully");
    }

    /**
     * 确保配置目录存在
     */
    private void ensureConfigDirectoryExists() {
        Path configDir = Paths.get(DEFAULT_CONFIG_DIR);
        if (!Files.exists(configDir)) {
            try {
                Files.createDirectories(configDir);
                log.info("Created configuration directory: {}", DEFAULT_CONFIG_DIR);
            } catch (IOException e) {
                log.error("Failed to create configuration directory", e);
                throw new RuntimeException("Failed to create configuration directory", e);
            }
        }
    }

    /**
     * 加载所有配置
     */
    private void loadAllConfigurations() {
        // 加载默认配置
        loadDefaultConfigurations();
        
        // 从文件加载配置
        loadSystemConfig();
        loadProtocolConfigs();
        loadRoutingRules();
        
        // 合并默认配置和文件配置
        mergeConfigurations();
    }

    /**
     * 加载默认配置
     */
    private void loadDefaultConfigurations() {
        try {
            configLock.writeLock().lock();
            
            // 默认系统配置
            systemConfig.put("maxConnections", 100);
            systemConfig.put("connectionTimeoutMs", 30000);
            systemConfig.put("retryCount", 3);
            systemConfig.put("bufferSize", 8192);
            systemConfig.put("threadPoolSize", Runtime.getRuntime().availableProcessors() * 2);
            systemConfig.put("heartbeatIntervalMs", 60000);
            systemConfig.put("maxMessageSize", 1048576); // 1MB
            
            // 默认协议配置
            protocolConfigs.put("SOME_IP", createDefaultSomeIpConfig());
            protocolConfigs.put("DDS", createDefaultDdsConfig());
            protocolConfigs.put("DO_IP", createDefaultDoIpConfig());
            protocolConfigs.put("TSN", createDefaultTsnConfig());
            
            // 默认路由规则
            routingRules.add(createDefaultDiagnosticRoutingRule());
            routingRules.add(createDefaultTimeSensitiveRoutingRule());
            routingRules.add(createDefaultEventRoutingRule());
            
        } finally {
            configLock.writeLock().unlock();
        }
    }

    /**
     * 创建默认SOME/IP协议配置
     */
    private ProtocolConfig createDefaultSomeIpConfig() {
        ProtocolConfig config = new ProtocolConfig();
        config.setProtocolType("SOME_IP");
        config.setPort(30490);
        config.setEnableTcp(true);
        config.setEnableUdp(true);
        config.setMaxMessageSize(2000);
        config.setConnectionTimeoutMs(10000);
        
        Map<String, Object> properties = new HashMap<>();
        properties.put("serviceDiscoveryPort", 30490);
        properties.put("useStaticServiceEntries", true);
        properties.put("enableSecurity", false);
        config.setProperties(properties);
        
        return config;
    }

    /**
     * 创建默认DDS协议配置
     */
    private ProtocolConfig createDefaultDdsConfig() {
        ProtocolConfig config = new ProtocolConfig();
        config.setProtocolType("DDS");
        config.setPort(7400);
        config.setEnableTcp(true);
        config.setEnableUdp(true);
        config.setMaxMessageSize(65536);
        config.setConnectionTimeoutMs(15000);
        
        Map<String, Object> properties = new HashMap<>();
        properties.put("domainId", 0);
        properties.put("reliabilityQos", "RELIABLE");
        properties.put("durabilityQos", "VOLATILE");
        properties.put("historyDepth", 10);
        config.setProperties(properties);
        
        return config;
    }

    /**
     * 创建默认DoIP协议配置
     */
    private ProtocolConfig createDefaultDoIpConfig() {
        ProtocolConfig config = new ProtocolConfig();
        config.setProtocolType("DO_IP");
        config.setPort(13400);
        config.setEnableTcp(true);
        config.setEnableUdp(false);
        config.setMaxMessageSize(65536);
        config.setConnectionTimeoutMs(60000);
        
        Map<String, Object> properties = new HashMap<>();
        properties.put("enableRoutingActivation", true);
        properties.put("defaultRoutingActivationType", "DEFAULT_ACTIVATION");
        properties.put("enableDiagnosticsOverDoIP", true);
        config.setProperties(properties);
        
        return config;
    }

    /**
     * 创建默认TSN协议配置
     */
    private ProtocolConfig createDefaultTsnConfig() {
        ProtocolConfig config = new ProtocolConfig();
        config.setProtocolType("TSN");
        config.setPort(5000);
        config.setEnableTcp(false);
        config.setEnableUdp(true);
        config.setMaxMessageSize(1500);
        config.setConnectionTimeoutMs(5000);
        
        Map<String, Object> properties = new HashMap<>();
        properties.put("priority", 7);
        properties.put("timeSensitiveEnabled", true);
        properties.put("latencyBudgetMs", 10);
        properties.put("periodicTransmissionEnabled", true);
        properties.put("cycleTimeUs", 100000); // 100ms
        config.setProperties(properties);
        
        return config;
    }

    /**
     * 创建默认诊断消息路由规则
     */
    private RoutingRuleConfig createDefaultDiagnosticRoutingRule() {
        RoutingRuleConfig rule = new RoutingRuleConfig();
        rule.setRuleId("RULE_DIAGNOSTIC");
        rule.setName("Diagnostic Messages Routing");
        rule.setDescription("Route diagnostic messages to DoIP protocol");
        rule.setPriority(100);
        
        Map<String, String> conditions = new HashMap<>();
        conditions.put("messageType", "DIAGNOSTIC");
        rule.setConditions(conditions);
        
        Map<String, Object> actions = new HashMap<>();
        actions.put("targetProtocol", "DO_IP");
        actions.put("requireAck", true);
        actions.put("maxRetry", 3);
        rule.setActions(actions);
        
        return rule;
    }

    /**
     * 创建默认时间敏感消息路由规则
     */
    private RoutingRuleConfig createDefaultTimeSensitiveRoutingRule() {
        RoutingRuleConfig rule = new RoutingRuleConfig();
        rule.setRuleId("RULE_TIME_SENSITIVE");
        rule.setName("Time Sensitive Messages Routing");
        rule.setDescription("Route time sensitive messages to TSN protocol");
        rule.setPriority(200);
        
        Map<String, String> conditions = new HashMap<>();
        conditions.put("timeSensitive", "true");
        conditions.put("priority", "HIGH");
        rule.setConditions(conditions);
        
        Map<String, Object> actions = new HashMap<>();
        actions.put("targetProtocol", "TSN");
        actions.put("latencyBudgetMs", 10);
        actions.put("maxDelayMs", 50);
        rule.setActions(actions);
        
        return rule;
    }

    /**
     * 创建默认事件消息路由规则
     */
    private RoutingRuleConfig createDefaultEventRoutingRule() {
        RoutingRuleConfig rule = new RoutingRuleConfig();
        rule.setRuleId("RULE_EVENT");
        rule.setName("Event Messages Routing");
        rule.setDescription("Route event messages to DDS protocol");
        rule.setPriority(50);
        
        Map<String, String> conditions = new HashMap<>();
        conditions.put("messageType", "EVENT");
        rule.setConditions(conditions);
        
        Map<String, Object> actions = new HashMap<>();
        actions.put("targetProtocol", "DDS");
        actions.put("reliability", "RELIABLE");
        actions.put("multicast", true);
        rule.setActions(actions);
        
        return rule;
    }

    /**
     * 加载系统配置
     */
    private void loadSystemConfig() {
        try {
            Path configPath = Paths.get(DEFAULT_CONFIG_DIR, SYSTEM_CONFIG_FILE);
            if (Files.exists(configPath)) {
                // 读取JSON配置文件
                String content = new String(Files.readAllBytes(configPath));
                // 这里应该使用JSON解析库，简单示例中使用伪代码
                // JSONObject jsonConfig = new JSONObject(content);
                // jsonConfig.keySet().forEach(key -> systemConfig.put(key, jsonConfig.get(key)));
                log.info("Loaded system configuration from file");
            }
        } catch (IOException e) {
            log.warn("Failed to load system configuration from file, using defaults", e);
        }
    }

    /**
     * 加载协议配置
     */
    private void loadProtocolConfigs() {
        try {
            Path configPath = Paths.get(DEFAULT_CONFIG_DIR, PROTOCOL_CONFIG_FILE);
            if (Files.exists(configPath)) {
                // 读取JSON配置文件
                String content = new String(Files.readAllBytes(configPath));
                // 这里应该使用JSON解析库，简单示例中使用伪代码
                // JSONArray jsonProtocols = new JSONArray(content);
                // for (int i = 0; i < jsonProtocols.length(); i++) {
                //     JSONObject jsonProtocol = jsonProtocols.getJSONObject(i);
                //     ProtocolConfig protocolConfig = parseProtocolConfig(jsonProtocol);
                //     protocolConfigs.put(protocolConfig.getProtocolType(), protocolConfig);
                // }
                log.info("Loaded protocol configurations from file");
            }
        } catch (IOException e) {
            log.warn("Failed to load protocol configurations from file, using defaults", e);
        }
    }

    /**
     * 加载路由规则配置
     */
    private void loadRoutingRules() {
        try {
            Path configPath = Paths.get(DEFAULT_CONFIG_DIR, ROUTING_CONFIG_FILE);
            if (Files.exists(configPath)) {
                // 读取JSON配置文件
                String content = new String(Files.readAllBytes(configPath));
                // 这里应该使用JSON解析库，简单示例中使用伪代码
                // JSONArray jsonRules = new JSONArray(content);
                // for (int i = 0; i < jsonRules.length(); i++) {
                //     JSONObject jsonRule = jsonRules.getJSONObject(i);
                //     RoutingRuleConfig ruleConfig = parseRoutingRuleConfig(jsonRule);
                //     routingRules.add(ruleConfig);
                // }
                log.info("Loaded routing rules from file");
            }
        } catch (IOException e) {
            log.warn("Failed to load routing rules from file, using defaults", e);
        }
    }

    /**
     * 合并配置
     */
    private void mergeConfigurations() {
        // 在实际实现中，这里应该合并默认配置和文件配置
        // 通常文件配置会覆盖默认配置
    }

    /**
     * 保存所有配置到文件
     */
    public void saveAllConfigurations() {
        try {
            configLock.readLock().lock();
            
            saveSystemConfig();
            saveProtocolConfigs();
            saveRoutingRules();
            
            log.info("All configurations saved successfully");
        } finally {
            configLock.readLock().unlock();
        }
    }

    /**
     * 保存系统配置到文件
     */
    private void saveSystemConfig() {
        try {
            Path configPath = Paths.get(DEFAULT_CONFIG_DIR, SYSTEM_CONFIG_FILE);
            // 这里应该使用JSON序列化库，简单示例中使用伪代码
            // String jsonContent = toJson(systemConfig);
            // Files.write(configPath, jsonContent.getBytes());
        } catch (IOException e) {
            log.error("Failed to save system configuration", e);
        }
    }

    /**
     * 保存协议配置到文件
     */
    private void saveProtocolConfigs() {
        try {
            Path configPath = Paths.get(DEFAULT_CONFIG_DIR, PROTOCOL_CONFIG_FILE);
            // 这里应该使用JSON序列化库，简单示例中使用伪代码
            // String jsonContent = toJson(new ArrayList<>(protocolConfigs.values()));
            // Files.write(configPath, jsonContent.getBytes());
        } catch (IOException e) {
            log.error("Failed to save protocol configurations", e);
        }
    }

    /**
     * 保存路由规则配置到文件
     */
    private void saveRoutingRules() {
        try {
            Path configPath = Paths.get(DEFAULT_CONFIG_DIR, ROUTING_CONFIG_FILE);
            // 这里应该使用JSON序列化库，简单示例中使用伪代码
            // String jsonContent = toJson(routingRules);
            // Files.write(configPath, jsonContent.getBytes());
        } catch (IOException e) {
            log.error("Failed to save routing rules", e);
        }
    }

    /**
     * 获取系统配置值
     */
    public <T> T getSystemConfig(String key, T defaultValue) {
        // 尝试从缓存获取
        String cacheKey = "system:" + key;
        T cachedValue = (T) configCache.get(cacheKey);
        if (cachedValue != null) {
            return cachedValue;
        }
        
        // 从配置中获取
        try {
            configLock.readLock().lock();
            T value = (T) systemConfig.getOrDefault(key, defaultValue);
            // 缓存结果
            configCache.put(cacheKey, value);
            return value;
        } finally {
            configLock.readLock().unlock();
        }
    }

    /**
     * 设置系统配置值
     */
    public void setSystemConfig(String key, Object value) {
        try {
            configLock.writeLock().lock();
            Object oldValue = systemConfig.put(key, value);
            
            // 清除缓存
            String cacheKey = "system:" + key;
            configCache.remove(cacheKey);
            
            // 通知监听器
            notifyConfigurationChange("system", key, oldValue, value);
        } finally {
            configLock.writeLock().unlock();
        }
    }

    /**
     * 获取协议配置
     */
    public ProtocolConfig getProtocolConfig(String protocolType) {
        try {
            configLock.readLock().lock();
            return protocolConfigs.get(protocolType);
        } finally {
            configLock.readLock().unlock();
        }
    }

    /**
     * 更新协议配置
     */
    public void updateProtocolConfig(ProtocolConfig config) {
        try {
            configLock.writeLock().lock();
            ProtocolConfig oldConfig = protocolConfigs.put(config.getProtocolType(), config);
            
            // 通知监听器
            notifyConfigurationChange("protocol", config.getProtocolType(), oldConfig, config);
        } finally {
            configLock.writeLock().unlock();
        }
    }

    /**
     * 获取所有路由规则
     */
    public List<RoutingRuleConfig> getRoutingRules() {
        try {
            configLock.readLock().lock();
            return new ArrayList<>(routingRules);
        } finally {
            configLock.readLock().unlock();
        }
    }

    /**
     * 添加路由规则
     */
    public void addRoutingRule(RoutingRuleConfig rule) {
        try {
            configLock.writeLock().lock();
            routingRules.add(rule);
            // 按优先级排序
            routingRules.sort(Comparator.comparingInt(RoutingRuleConfig::getPriority).reversed());
            
            // 通知监听器
            notifyConfigurationChange("routing", rule.getRuleId(), null, rule);
        } finally {
            configLock.writeLock().unlock();
        }
    }

    /**
     * 更新路由规则
     */
    public void updateRoutingRule(RoutingRuleConfig rule) {
        try {
            configLock.writeLock().lock();
            for (int i = 0; i < routingRules.size(); i++) {
                if (routingRules.get(i).getRuleId().equals(rule.getRuleId())) {
                    RoutingRuleConfig oldRule = routingRules.set(i, rule);
                    // 重新排序
                    routingRules.sort(Comparator.comparingInt(RoutingRuleConfig::getPriority).reversed());
                    
                    // 通知监听器
                    notifyConfigurationChange("routing", rule.getRuleId(), oldRule, rule);
                    return;
                }
            }
            // 如果规则不存在，则添加
            routingRules.add(rule);
            routingRules.sort(Comparator.comparingInt(RoutingRuleConfig::getPriority).reversed());
            notifyConfigurationChange("routing", rule.getRuleId(), null, rule);
        } finally {
            configLock.writeLock().unlock();
        }
    }

    /**
     * 删除路由规则
     */
    public void removeRoutingRule(String ruleId) {
        try {
            configLock.writeLock().lock();
            RoutingRuleConfig removedRule = null;
            for (Iterator<RoutingRuleConfig> it = routingRules.iterator(); it.hasNext();) {
                RoutingRuleConfig rule = it.next();
                if (rule.getRuleId().equals(ruleId)) {
                    removedRule = rule;
                    it.remove();
                    break;
                }
            }
            
            // 通知监听器
            if (removedRule != null) {
                notifyConfigurationChange("routing", ruleId, removedRule, null);
            }
        } finally {
            configLock.writeLock().unlock();
        }
    }

    /**
     * 注册配置变更监听器
     */
    public void registerListener(String configType, ConfigurationChangeListener listener) {
        listeners.computeIfAbsent(configType, k -> Collections.synchronizedList(new ArrayList<>()))
                 .add(listener);
    }

    /**
     * 注销配置变更监听器
     */
    public void unregisterListener(String configType, ConfigurationChangeListener listener) {
        List<ConfigurationChangeListener> configListeners = listeners.get(configType);
        if (configListeners != null) {
            configListeners.remove(listener);
        }
    }

    /**
     * 通知配置变更
     */
    private void notifyConfigurationChange(String configType, String key, Object oldValue, Object newValue) {
        List<ConfigurationChangeListener> configListeners = listeners.get(configType);
        if (configListeners != null) {
            ConfigurationChangeEvent event = new ConfigurationChangeEvent(configType, key, oldValue, newValue);
            for (ConfigurationChangeListener listener : configListeners) {
                try {
                    listener.onConfigurationChanged(event);
                } catch (Exception e) {
                    log.error("Error notifying configuration change listener", e);
                }
            }
        }
    }

    /**
     * 配置变更监听器接口
     */
    public interface ConfigurationChangeListener {
        void onConfigurationChanged(ConfigurationChangeEvent event);
    }

    /**
     * 配置变更事件
     */
    @Data
    public static class ConfigurationChangeEvent {
        private final String configType;
        private final String key;
        private final Object oldValue;
        private final Object newValue;
    }

    /**
     * 协议配置
     */
    @Data
    public static class ProtocolConfig {
        private String protocolType;
        private int port;
        private boolean enableTcp;
        private boolean enableUdp;
        private int maxMessageSize;
        private int connectionTimeoutMs;
        private Map<String, Object> properties = new HashMap<>();
    }

    /**
     * 路由规则配置
     */
    @Data
    public static class RoutingRuleConfig {
        private String ruleId;
        private String name;
        private String description;
        private int priority;
        private Map<String, String> conditions = new HashMap<>();
        private Map<String, Object> actions = new HashMap<>();
    }

    /**
     * 获取配置值，支持表达式解析
     */
    public <T> T evaluateConfig(String expression, Class<T> targetType, T defaultValue) {
        // 简单实现，实际应该支持复杂表达式解析
        if (expression.contains("${")) {
            // 替换变量引用
            for (String key : systemConfig.keySet()) {
                String placeholder = "${" + key + "}";
                if (expression.contains(placeholder)) {
                    expression = expression.replace(placeholder, String.valueOf(systemConfig.get(key)));
                }
            }
        }
        
        // 尝试转换为目标类型
        try {
            if (targetType == String.class) {
                return targetType.cast(expression);
            } else if (targetType == Integer.class) {
                return targetType.cast(Integer.parseInt(expression));
            } else if (targetType == Long.class) {
                return targetType.cast(Long.parseLong(expression));
            } else if (targetType == Boolean.class) {
                return targetType.cast(Boolean.parseBoolean(expression));
            } else if (targetType == Double.class) {
                return targetType.cast(Double.parseDouble(expression));
            }
        } catch (Exception e) {
            log.warn("Failed to evaluate configuration expression: {}, using default: {}", expression, defaultValue);
        }
        
        return defaultValue;
    }
}