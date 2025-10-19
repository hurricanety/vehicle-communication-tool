package com.vehicle.communication;

import com.vehicle.communication.config.VehicleConfig;
import com.vehicle.communication.protocol.ProtocolLibraryConfig;
import com.vehicle.communication.protocol.ProtocolLibraryTester;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 协议库集成测试主类
 * 用于测试真实协议库的集成和功能
 */
public class ProtocolLibraryIntegrationTest {
    private static final Logger logger = LoggerFactory.getLogger(ProtocolLibraryIntegrationTest.class);
    
    public static void main(String[] args) {
        logger.info("Starting Protocol Library Integration Test");
        
        try {
            // 加载配置
            VehicleConfig config = loadConfiguration();
            
            // 验证配置
            if (!config.validate()) {
                logger.error("Invalid configuration");
                System.exit(1);
            }
            
            // 创建协议库配置
            ProtocolLibraryConfig libraryConfig = new ProtocolLibraryConfig(config);
            
            // 创建测试器
            ProtocolLibraryTester tester = new ProtocolLibraryTester(config);
            
            // 启动协议处理器
            tester.startAllHandlers();
            
            // 等待启动完成
            Thread.sleep(2000);
            
            // 运行协议测试
            logger.info("Running protocol library tests...");
            
            // 测试SOME/IP协议
            tester.runSomeIpTests();
            
            // 测试DoIP协议
            tester.runDoIpTests();
            
            // 测试TSN协议
            tester.runTsnTests();
            
            // 获取测试统计
            ProtocolLibraryTester.TestStatistics stats = tester.getTestStatistics();
            
            // 输出测试结果
            logger.info("=== Protocol Library Integration Test Results ===");
            logger.info("SOME/IP Tests: {} passed", stats.getSomeIpTests());
            logger.info("DoIP Tests: {} passed", stats.getDoIpTests());
            logger.info("TSN Tests: {} passed", stats.getTsnTests());
            logger.info("Total Tests: {} passed, {} failed", 
                       stats.getPassedTests(), stats.getFailedTests());
            logger.info("Success Rate: {}%", 
                       (double) stats.getPassedTests() / stats.getTotalTests() * 100);
            
            // 停止协议处理器
            tester.stopAllHandlers();
            
            logger.info("Protocol Library Integration Test completed");
            
        } catch (Exception e) {
            logger.error("Protocol Library Integration Test failed", e);
            System.exit(1);
        }
    }
    
    /**
     * 加载配置
     */
    private static VehicleConfig loadConfiguration() {
        VehicleConfig config = new VehicleConfig();
        
        // 从系统属性加载配置
        String someIpEnabled = System.getProperty("someip.enabled", "true");
        String doIpEnabled = System.getProperty("doip.enabled", "true");
        String tsnEnabled = System.getProperty("tsn.enabled", "false");
        String maxThreads = System.getProperty("max.threads", "4");
        String localIp = System.getProperty("local.ip", "192.168.1.100");
        
        config.setSomeIpEnabled(Boolean.parseBoolean(someIpEnabled));
        config.setDoIpEnabled(Boolean.parseBoolean(doIpEnabled));
        config.setTsnEnabled(Boolean.parseBoolean(tsnEnabled));
        config.setMaxThreads(Integer.parseInt(maxThreads));
        config.setLocalIpAddress(localIp);
        
        // 设置自定义配置
        config.setCustomConfig("vehicle.ecu.id", System.getProperty("ecu.id", "ECU_001"));
        config.setCustomConfig("vehicle.ecu.type", System.getProperty("ecu.type", "GATEWAY"));
        
        return config;
    }
}


