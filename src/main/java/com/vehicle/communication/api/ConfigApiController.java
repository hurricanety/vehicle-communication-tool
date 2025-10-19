package com.vehicle.communication.api;

import com.vehicle.communication.config.CommunicationConfig;
import com.vehicle.communication.config.ConfigManager;
import com.vehicle.communication.config.ConfigService;
import com.vehicle.communication.config.SomeIpConfig;
import com.vehicle.communication.config.DdsConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 配置管理REST API控制器
 */
@RestController
@RequestMapping("/api/configs")
public class ConfigApiController {
    
    @Autowired
    private ConfigManager configManager;
    
    @Autowired
    private ConfigService configService;

    /**
     * 获取所有配置
     */
    @GetMapping
    public ResponseEntity<?> getAllConfigs() {
        try {
            List<CommunicationConfig> configs = configService.getAllConfigs();
            return ResponseEntity.ok(configs);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to retrieve configurations",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 根据协议类型获取配置
     */
    @GetMapping("/protocol/{protocolType}")
    public ResponseEntity<?> getConfigsByProtocol(@PathVariable String protocolType) {
        try {
            List<CommunicationConfig> configs = configService.getConfigsByProtocol(protocolType);
            return ResponseEntity.ok(configs);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to retrieve configurations by protocol",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 获取指定配置
     */
    @GetMapping("/{name}")
    public ResponseEntity<?> getConfig(@PathVariable String name) {
        CommunicationConfig config = configManager.getConfig(name);
        if (config == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                    "error", "Configuration not found",
                    "name", name
            ));
        }
        return ResponseEntity.ok(config);
    }

    /**
     * 创建新配置
     */
    @PostMapping
    public ResponseEntity<?> createConfig(@RequestBody Map<String, Object> configData) {
        try {
            // 根据协议类型创建相应的配置对象
            String protocolType = (String) configData.get("protocolType");
            CommunicationConfig config;
            
            if ("SOME_IP".equals(protocolType)) {
                config = createSomeIpConfig(configData);
            } else if ("DDS".equals(protocolType)) {
                config = createDdsConfig(configData);
            } else {
                config = new CommunicationConfig();
                config.setProtocolType(protocolType);
            }
            
            // 设置通用属性
            config.setName((String) configData.get("name"));
            config.setDescription((String) configData.get("description"));
            config.setEcuIp((String) configData.get("ecuIp"));
            if (configData.containsKey("port")) {
                config.setPort(Integer.parseInt(configData.get("port").toString()));
            }
            
            // 保存配置
            configService.saveConfig(config);
            return ResponseEntity.status(HttpStatus.CREATED).body(config);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to create configuration",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 更新配置
     */
    @PutMapping("/{name}")
    public ResponseEntity<?> updateConfig(@PathVariable String name, @RequestBody Map<String, Object> configData) {
        try {
            // 检查配置是否存在
            if (!configService.existsConfig(name)) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "error", "Configuration not found",
                        "name", name
                ));
            }
            
            // 创建新的配置对象并保存
            CommunicationConfig config = createConfigFromData(name, configData);
            configService.saveConfig(config);
            
            return ResponseEntity.ok(config);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to update configuration",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 删除配置
     */
    @DeleteMapping("/{name}")
    public ResponseEntity<?> deleteConfig(@PathVariable String name) {
        try {
            if (!configService.existsConfig(name)) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "error", "Configuration not found",
                        "name", name
                ));
            }
            
            configService.deleteConfig(name);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Configuration deleted successfully"
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to delete configuration",
                    "message", e.getMessage()
            ));
        }
    }

    /**
     * 从配置数据创建配置对象
     */
    private CommunicationConfig createConfigFromData(String name, Map<String, Object> configData) {
        String protocolType = (String) configData.get("protocolType");
        CommunicationConfig config;
        
        if ("SOME_IP".equals(protocolType)) {
            config = createSomeIpConfig(configData);
        } else if ("DDS".equals(protocolType)) {
            config = createDdsConfig(configData);
        } else {
            config = new CommunicationConfig();
            config.setProtocolType(protocolType);
        }
        
        config.setName(name);
        config.setDescription((String) configData.get("description"));
        config.setEcuIp((String) configData.get("ecuIp"));
        if (configData.containsKey("port")) {
            config.setPort(Integer.parseInt(configData.get("port").toString()));
        }
        
        return config;
    }

    /**
     * 创建SOME/IP配置
     */
    private SomeIpConfig createSomeIpConfig(Map<String, Object> configData) {
        SomeIpConfig config = new SomeIpConfig();
        
        if (configData.containsKey("serviceId")) {
            config.setServiceId(Long.parseLong(configData.get("serviceId").toString()));
        }
        if (configData.containsKey("instanceId")) {
            config.setInstanceId(Long.parseLong(configData.get("instanceId").toString()));
        }
        if (configData.containsKey("methodId")) {
            config.setMethodId(Long.parseLong(configData.get("methodId").toString()));
        }
        if (configData.containsKey("eventGroupId")) {
            config.setEventGroupId(Long.parseLong(configData.get("eventGroupId").toString()));
        }
        
        return config;
    }

    /**
     * 创建DDS配置
     */
    private DdsConfig createDdsConfig(Map<String, Object> configData) {
        DdsConfig config = new DdsConfig();
        
        if (configData.containsKey("domainId")) {
            config.setDomainId(Integer.parseInt(configData.get("domainId").toString()));
        }
        if (configData.containsKey("topicName")) {
            config.setTopicName((String) configData.get("topicName"));
        }
        if (configData.containsKey("qosPolicy")) {
            config.setQosPolicy((String) configData.get("qosPolicy"));
        }
        
        return config;
    }

    /**
     * 导出配置到文件
     */
    @PostMapping("/{name}/export")
    public ResponseEntity<?> exportConfig(@PathVariable String name, @RequestParam String format) {
        try {
            CommunicationConfig config = configManager.getConfig(name);
            if (config == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "error", "Configuration not found",
                        "name", name
                ));
            }
            
            // 导出配置到指定格式的文件
            String filePath = configManager.saveConfig(config, format);
            
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "filePath", filePath
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Failed to export configuration",
                    "message", e.getMessage()
            ));
        }
    }
}