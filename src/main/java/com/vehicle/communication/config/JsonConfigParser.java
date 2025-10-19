package com.vehicle.communication.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.CollectionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * JSON配置文件解析器
 */
@Component
public class JsonConfigParser implements ConfigParser<CommunicationConfig> {
    private static final Logger logger = LoggerFactory.getLogger(JsonConfigParser.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public CommunicationConfig parse(String filePath) {
        try {
            File file = new File(filePath);
            CommunicationConfig config = objectMapper.readValue(file, CommunicationConfig.class);
            return resolveConfigType(config);
        } catch (IOException e) {
            logger.error("Failed to parse JSON config file: {}", filePath, e);
            throw new RuntimeException("Failed to parse JSON config file", e);
        }
    }

    @Override
    public List<CommunicationConfig> parseList(String filePath) {
        try {
            File file = new File(filePath);
            CollectionType listType = objectMapper.getTypeFactory().constructCollectionType(List.class, CommunicationConfig.class);
            List<CommunicationConfig> configs = objectMapper.readValue(file, listType);
            return configs.stream().map(this::resolveConfigType).collect(java.util.stream.Collectors.toList());
        } catch (IOException e) {
            logger.error("Failed to parse JSON config list file: {}", filePath, e);
            throw new RuntimeException("Failed to parse JSON config list file", e);
        }
    }

    @Override
    public void save(CommunicationConfig config, String filePath) {
        try {
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(new File(filePath), config);
        } catch (IOException e) {
            logger.error("Failed to save JSON config file: {}", filePath, e);
            throw new RuntimeException("Failed to save JSON config file", e);
        }
    }

    @Override
    public void saveList(List<CommunicationConfig> configs, String filePath) {
        try {
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(new File(filePath), configs);
        } catch (IOException e) {
            logger.error("Failed to save JSON config list file: {}", filePath, e);
            throw new RuntimeException("Failed to save JSON config list file", e);
        }
    }

    /**
     * 根据协议类型解析为具体的配置类
     */
    private CommunicationConfig resolveConfigType(CommunicationConfig config) {
        if (config == null || config.getProtocolType() == null) {
            return config;
        }
        
        try {
            if ("SOME_IP".equalsIgnoreCase(config.getProtocolType())) {
                SomeIpConfig someIpConfig = new SomeIpConfig();
                objectMapper.updateValue(someIpConfig, objectMapper.convertValue(config, java.util.Map.class));
                someIpConfig.setServiceId(config.getProtocolParam("serviceId"));
                someIpConfig.setInstanceId(config.getProtocolParam("instanceId"));
                someIpConfig.setMethodId(config.getProtocolParam("methodId"));
                someIpConfig.setEventGroupId(config.getProtocolParam("eventGroupId"));
                return someIpConfig;
            } else if ("DDS".equalsIgnoreCase(config.getProtocolType())) {
                DdsConfig ddsConfig = new DdsConfig();
                objectMapper.updateValue(ddsConfig, objectMapper.convertValue(config, java.util.Map.class));
                ddsConfig.setDomainId(config.getProtocolParam("domainId"));
                ddsConfig.setTopicName(config.getProtocolParam("topicName"));
                return ddsConfig;
            }
        } catch (Exception e) {
            logger.warn("Failed to resolve config type, using base config instead", e);
        }
        return config;
    }
}