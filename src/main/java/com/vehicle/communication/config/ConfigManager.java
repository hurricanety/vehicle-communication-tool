package com.vehicle.communication.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 配置管理器
 */
@Component
public class ConfigManager {
    private final Map<String, ConfigParser<CommunicationConfig>> parsers = new HashMap<>();
    private final Map<String, CommunicationConfig> configCache = new HashMap<>();

    @Autowired
    public ConfigManager(JsonConfigParser jsonConfigParser, YamlConfigParser yamlConfigParser) {
        parsers.put("json", jsonConfigParser);
        parsers.put("yaml", yamlConfigParser);
        parsers.put("yml", yamlConfigParser);
    }

    /**
     * 加载配置文件
     */
    public CommunicationConfig loadConfig(String filePath) {
        String extension = getFileExtension(filePath).toLowerCase();
        ConfigParser<CommunicationConfig> parser = parsers.get(extension);
        if (parser == null) {
            throw new IllegalArgumentException("Unsupported file format: " + extension);
        }

        CommunicationConfig config = parser.parse(filePath);
        configCache.put(config.getName(), config);
        return config;
    }

    /**
     * 加载配置文件列表
     */
    public List<CommunicationConfig> loadConfigList(String filePath) {
        String extension = getFileExtension(filePath).toLowerCase();
        ConfigParser<CommunicationConfig> parser = parsers.get(extension);
        if (parser == null) {
            throw new IllegalArgumentException("Unsupported file format: " + extension);
        }

        List<CommunicationConfig> configs = parser.parseList(filePath);
        configs.forEach(config -> configCache.put(config.getName(), config));
        return configs;
    }

    /**
     * 保存配置
     */
    public void saveConfig(CommunicationConfig config, String filePath) {
        String extension = getFileExtension(filePath).toLowerCase();
        ConfigParser<CommunicationConfig> parser = parsers.get(extension);
        if (parser == null) {
            throw new IllegalArgumentException("Unsupported file format: " + extension);
        }

        parser.save(config, filePath);
        configCache.put(config.getName(), config);
    }

    /**
     * 根据名称获取配置
     */
    public Optional<CommunicationConfig> getConfig(String name) {
        return Optional.ofNullable(configCache.get(name));
    }

    /**
     * 获取SOME/IP配置
     */
    public Optional<SomeIpConfig> getSomeIpConfig(String name) {
        return getConfig(name).filter(config -> config instanceof SomeIpConfig)
                .map(config -> (SomeIpConfig) config);
    }

    /**
     * 获取DDS配置
     */
    public Optional<DdsConfig> getDdsConfig(String name) {
        return getConfig(name).filter(config -> config instanceof DdsConfig)
                .map(config -> (DdsConfig) config);
    }

    /**
     * 清除配置缓存
     */
    public void clearCache() {
        configCache.clear();
    }

    /**
     * 获取文件扩展名
     */
    private String getFileExtension(String filePath) {
        int lastDotIndex = filePath.lastIndexOf('.');
        if (lastDotIndex > 0) {
            return filePath.substring(lastDotIndex + 1);
        }
        return "";
    }
}