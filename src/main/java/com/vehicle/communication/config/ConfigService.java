package com.vehicle.communication.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vehicle.communication.entity.ConfigEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 配置服务类
 */
@Service
public class ConfigService {
    @Autowired
    private ConfigRepository configRepository;
    
    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 保存配置到数据库
     */
    @Transactional
    public ConfigEntity saveConfig(CommunicationConfig config, String createdBy) {
        try {
            // 检查是否已存在
            Optional<ConfigEntity> existing = configRepository.findByName(config.getName());
            ConfigEntity entity;
            int version = 1;
            
            if (existing.isPresent()) {
                entity = existing.get();
                version = entity.getVersion() + 1; // 版本递增
            } else {
                entity = new ConfigEntity();
            }
            
            entity.setName(config.getName());
            entity.setDescription(config.getDescription());
            entity.setConfigData(objectMapper.writeValueAsString(config));
            entity.setProtocolType(config.getProtocolType());
            entity.setVersion(version);
            entity.setCreatedBy(createdBy);
            entity.setUpdatedBy(createdBy);
            
            return configRepository.save(entity);
        } catch (Exception e) {
            throw new RuntimeException("Failed to save config to database", e);
        }
    }

    /**
     * 从数据库加载配置
     */
    public Optional<CommunicationConfig> loadConfig(String name) {
        try {
            return configRepository.findByName(name)
                    .map(entity -> {
                        try {
                            return objectMapper.readValue(entity.getConfigData(), CommunicationConfig.class);
                        } catch (Exception e) {
                            throw new RuntimeException("Failed to parse config data", e);
                        }
                    });
        } catch (Exception e) {
            throw new RuntimeException("Failed to load config from database", e);
        }
    }

    /**
     * 获取所有配置
     */
    public List<ConfigEntity> getAllConfigs() {
        return configRepository.findAll();
    }

    /**
     * 根据协议类型获取配置
     */
    public List<CommunicationConfig> getConfigsByProtocol(String protocolType) {
        try {
            return configRepository.findByProtocolType(protocolType).stream()
                    .map(entity -> {
                        try {
                            return objectMapper.readValue(entity.getConfigData(), CommunicationConfig.class);
                        } catch (Exception e) {
                            throw new RuntimeException("Failed to parse config data", e);
                        }
                    })
                    .collect(Collectors.toList());
        } catch (Exception e) {
            throw new RuntimeException("Failed to load configs by protocol", e);
        }
    }

    /**
     * 删除配置
     */
    @Transactional
    public void deleteConfig(String name) {
        configRepository.deleteByName(name);
    }

    /**
     * 检查配置是否存在
     */
    public boolean existsConfig(String name) {
        return configRepository.existsByName(name);
    }
}