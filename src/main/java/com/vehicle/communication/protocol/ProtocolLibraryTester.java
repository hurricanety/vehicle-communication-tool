package com.vehicle.communication.protocol;

import com.vehicle.communication.config.VehicleConfig;
import com.vehicle.communication.message.Message;
import com.vehicle.communication.protocol.someip.SomeIpHandler;
import com.vehicle.communication.protocol.doip.DoIpHandler;
import com.vehicle.communication.protocol.tsn.TsnHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 协议库测试工具
 * 用于测试真实协议库的功能和性能
 */
public class ProtocolLibraryTester {
    private static final Logger logger = LoggerFactory.getLogger(ProtocolLibraryTester.class);
    
    private final VehicleConfig config;
    private final SomeIpHandler someIpHandler;
    private final DoIpHandler doIpHandler;
    private final TsnHandler tsnHandler;
    
    // 测试统计
    private final AtomicInteger someIpTests = new AtomicInteger(0);
    private final AtomicInteger doIpTests = new AtomicInteger(0);
    private final AtomicInteger tsnTests = new AtomicInteger(0);
    private final AtomicInteger failedTests = new AtomicInteger(0);
    
    public ProtocolLibraryTester(VehicleConfig config) {
        this.config = config;
        this.someIpHandler = new SomeIpHandler(config);
        this.doIpHandler = new DoIpHandler(config);
        this.tsnHandler = new TsnHandler(config);
    }
    
    /**
     * 启动所有协议处理器
     */
    public void startAllHandlers() {
        try {
            if (config.isSomeIpEnabled()) {
                someIpHandler.start();
                logger.info("SOME/IP handler started for testing");
            }
            
            if (config.isDoIpEnabled()) {
                doIpHandler.start();
                logger.info("DoIP handler started for testing");
            }
            
            if (config.isTsnEnabled()) {
                tsnHandler.start();
                logger.info("TSN handler started for testing");
            }
            
        } catch (Exception e) {
            logger.error("Error starting protocol handlers", e);
        }
    }
    
    /**
     * 停止所有协议处理器
     */
    public void stopAllHandlers() {
        try {
            if (config.isSomeIpEnabled()) {
                someIpHandler.stop();
                logger.info("SOME/IP handler stopped");
            }
            
            if (config.isDoIpEnabled()) {
                doIpHandler.stop();
                logger.info("DoIP handler stopped");
            }
            
            if (config.isTsnEnabled()) {
                tsnHandler.stop();
                logger.info("TSN handler stopped");
            }
            
        } catch (Exception e) {
            logger.error("Error stopping protocol handlers", e);
        }
    }
    
    /**
     * 运行SOME/IP协议测试
     */
    public void runSomeIpTests() {
        if (!config.isSomeIpEnabled()) {
            logger.info("SOME/IP testing skipped - protocol disabled");
            return;
        }
        
        logger.info("Starting SOME/IP protocol tests...");
        
        try {
            // 测试1: 基本消息发送
            testSomeIpBasicMessage();
            
            // 测试2: 服务发现
            testSomeIpServiceDiscovery();
            
            // 测试3: 服务调用
            testSomeIpServiceCall();
            
            // 测试4: 性能测试
            testSomeIpPerformance();
            
            logger.info("SOME/IP protocol tests completed: {} tests, {} failed", 
                       someIpTests.get(), failedTests.get());
            
        } catch (Exception e) {
            logger.error("SOME/IP testing failed", e);
            failedTests.incrementAndGet();
        }
    }
    
    /**
     * 运行DoIP协议测试
     */
    public void runDoIpTests() {
        if (!config.isDoIpEnabled()) {
            logger.info("DoIP testing skipped - protocol disabled");
            return;
        }
        
        logger.info("Starting DoIP protocol tests...");
        
        try {
            // 测试1: 车辆识别
            testDoIpVehicleIdentification();
            
            // 测试2: 路由激活
            testDoIpRoutingActivation();
            
            // 测试3: 诊断消息
            testDoIpDiagnosticMessage();
            
            // 测试4: 性能测试
            testDoIpPerformance();
            
            logger.info("DoIP protocol tests completed: {} tests, {} failed", 
                       doIpTests.get(), failedTests.get());
            
        } catch (Exception e) {
            logger.error("DoIP testing failed", e);
            failedTests.incrementAndGet();
        }
    }
    
    /**
     * 运行TSN协议测试
     */
    public void runTsnTests() {
        if (!config.isTsnEnabled()) {
            logger.info("TSN testing skipped - protocol disabled");
            return;
        }
        
        logger.info("Starting TSN protocol tests...");
        
        try {
            // 测试1: 时间同步
            testTsnTimeSync();
            
            // 测试2: 时间敏感消息
            testTsnTimeSensitiveMessage();
            
            // 测试3: 调度测试
            testTsnScheduling();
            
            // 测试4: 性能测试
            testTsnPerformance();
            
            logger.info("TSN protocol tests completed: {} tests, {} failed", 
                       tsnTests.get(), failedTests.get());
            
        } catch (Exception e) {
            logger.error("TSN testing failed", e);
            failedTests.incrementAndGet();
        }
    }
    
    /**
     * 测试SOME/IP基本消息
     */
    private void testSomeIpBasicMessage() {
        try {
            Message message = createTestMessage("SOME_IP", 0x1001, 0x0001);
            message.setPayload("Test SOME/IP message".getBytes());
            
            CompletableFuture<Message> future = someIpHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                someIpTests.incrementAndGet();
                logger.info("SOME/IP basic message test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("SOME/IP basic message test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("SOME/IP basic message test failed", e);
        }
    }
    
    /**
     * 测试SOME/IP服务发现
     */
    private void testSomeIpServiceDiscovery() {
        try {
            Message message = createTestMessage("SOME_IP", 0xFFFF, 0x8100);
            message.setPayload("Service discovery request".getBytes());
            
            CompletableFuture<Message> future = someIpHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                someIpTests.incrementAndGet();
                logger.info("SOME/IP service discovery test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("SOME/IP service discovery test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("SOME/IP service discovery test failed", e);
        }
    }
    
    /**
     * 测试SOME/IP服务调用
     */
    private void testSomeIpServiceCall() {
        try {
            Message message = createTestMessage("SOME_IP", 0x1001, 0x0001);
            message.setPayload("Service call request".getBytes());
            
            CompletableFuture<Message> future = someIpHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                someIpTests.incrementAndGet();
                logger.info("SOME/IP service call test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("SOME/IP service call test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("SOME/IP service call test failed", e);
        }
    }
    
    /**
     * 测试SOME/IP性能
     */
    private void testSomeIpPerformance() {
        try {
            long startTime = System.currentTimeMillis();
            int messageCount = 100;
            
            for (int i = 0; i < messageCount; i++) {
                Message message = createTestMessage("SOME_IP", 0x1001, 0x0001);
                message.setPayload(("Performance test message " + i).getBytes());
                
                CompletableFuture<Message> future = someIpHandler.sendMessage(message);
                future.get(1, TimeUnit.SECONDS);
            }
            
            long endTime = System.currentTimeMillis();
            long duration = endTime - startTime;
            double messagesPerSecond = (double) messageCount / (duration / 1000.0);
            
            someIpTests.incrementAndGet();
            logger.info("SOME/IP performance test passed: {} messages/sec", messagesPerSecond);
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("SOME/IP performance test failed", e);
        }
    }
    
    /**
     * 测试DoIP车辆识别
     */
    private void testDoIpVehicleIdentification() {
        try {
            Message message = createTestMessage("DO_IP", 0x0001, 0x0000);
            message.setPayload("Vehicle identification request".getBytes());
            
            CompletableFuture<Message> future = doIpHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                doIpTests.incrementAndGet();
                logger.info("DoIP vehicle identification test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("DoIP vehicle identification test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("DoIP vehicle identification test failed", e);
        }
    }
    
    /**
     * 测试DoIP路由激活
     */
    private void testDoIpRoutingActivation() {
        try {
            Message message = createTestMessage("DO_IP", 0x0005, 0x0000);
            message.setPayload("Routing activation request".getBytes());
            
            CompletableFuture<Message> future = doIpHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                doIpTests.incrementAndGet();
                logger.info("DoIP routing activation test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("DoIP routing activation test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("DoIP routing activation test failed", e);
        }
    }
    
    /**
     * 测试DoIP诊断消息
     */
    private void testDoIpDiagnosticMessage() {
        try {
            Message message = createTestMessage("DO_IP", 0x8001, 0x0000);
            message.setPayload("Diagnostic message request".getBytes());
            
            CompletableFuture<Message> future = doIpHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                doIpTests.incrementAndGet();
                logger.info("DoIP diagnostic message test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("DoIP diagnostic message test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("DoIP diagnostic message test failed", e);
        }
    }
    
    /**
     * 测试DoIP性能
     */
    private void testDoIpPerformance() {
        try {
            long startTime = System.currentTimeMillis();
            int messageCount = 50; // DoIP消息较大，减少测试数量
            
            for (int i = 0; i < messageCount; i++) {
                Message message = createTestMessage("DO_IP", 0x8001, 0x0000);
                message.setPayload(("Performance test message " + i).getBytes());
                
                CompletableFuture<Message> future = doIpHandler.sendMessage(message);
                future.get(2, TimeUnit.SECONDS);
            }
            
            long endTime = System.currentTimeMillis();
            long duration = endTime - startTime;
            double messagesPerSecond = (double) messageCount / (duration / 1000.0);
            
            doIpTests.incrementAndGet();
            logger.info("DoIP performance test passed: {} messages/sec", messagesPerSecond);
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("DoIP performance test failed", e);
        }
    }
    
    /**
     * 测试TSN时间同步
     */
    private void testTsnTimeSync() {
        try {
            Message message = createTestMessage("TSN", 0x3001, 0x0001);
            message.setProtocolParam("timeSensitive", true);
            message.setPayload("Time sync request".getBytes());
            
            CompletableFuture<Message> future = tsnHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                tsnTests.incrementAndGet();
                logger.info("TSN time sync test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("TSN time sync test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("TSN time sync test failed", e);
        }
    }
    
    /**
     * 测试TSN时间敏感消息
     */
    private void testTsnTimeSensitiveMessage() {
        try {
            Message message = createTestMessage("TSN", 0x3001, 0x0001);
            message.setProtocolParam("timeSensitive", true);
            message.setProtocolParam("priority", 7);
            message.setPayload("Time sensitive message".getBytes());
            
            CompletableFuture<Message> future = tsnHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                tsnTests.incrementAndGet();
                logger.info("TSN time sensitive message test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("TSN time sensitive message test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("TSN time sensitive message test failed", e);
        }
    }
    
    /**
     * 测试TSN调度
     */
    private void testTsnScheduling() {
        try {
            Message message = createTestMessage("TSN", 0x3001, 0x0001);
            message.setProtocolParam("timeSensitive", true);
            message.setProtocolParam("scheduled", true);
            message.setPayload("Scheduled message".getBytes());
            
            CompletableFuture<Message> future = tsnHandler.sendMessage(message);
            Message response = future.get(5, TimeUnit.SECONDS);
            
            if (response != null) {
                tsnTests.incrementAndGet();
                logger.info("TSN scheduling test passed");
            } else {
                failedTests.incrementAndGet();
                logger.error("TSN scheduling test failed");
            }
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("TSN scheduling test failed", e);
        }
    }
    
    /**
     * 测试TSN性能
     */
    private void testTsnPerformance() {
        try {
            long startTime = System.currentTimeMillis();
            int messageCount = 200; // TSN消息较小，可以测试更多
            
            for (int i = 0; i < messageCount; i++) {
                Message message = createTestMessage("TSN", 0x3001, 0x0001);
                message.setProtocolParam("timeSensitive", true);
                message.setPayload(("Performance test message " + i).getBytes());
                
                CompletableFuture<Message> future = tsnHandler.sendMessage(message);
                future.get(1, TimeUnit.SECONDS);
            }
            
            long endTime = System.currentTimeMillis();
            long duration = endTime - startTime;
            double messagesPerSecond = (double) messageCount / (duration / 1000.0);
            
            tsnTests.incrementAndGet();
            logger.info("TSN performance test passed: {} messages/sec", messagesPerSecond);
            
        } catch (Exception e) {
            failedTests.incrementAndGet();
            logger.error("TSN performance test failed", e);
        }
    }
    
    /**
     * 创建测试消息
     */
    private Message createTestMessage(String protocolType, long serviceId, long methodId) {
        Message message = new Message();
        message.setProtocolType(protocolType);
        message.setServiceId(serviceId);
        message.setMethodId(methodId);
        message.setInstanceId(1);
        message.setType(Message.MessageType.REQUEST);
        message.setSource("TEST_CLIENT");
        message.setDestination("TEST_SERVER");
        message.setTimestamp(LocalDateTime.now());
        message.setMessageId("test_" + System.currentTimeMillis());
        return message;
    }
    
    /**
     * 获取测试统计
     */
    public TestStatistics getTestStatistics() {
        return new TestStatistics(
            someIpTests.get(),
            doIpTests.get(),
            tsnTests.get(),
            failedTests.get()
        );
    }
    
    /**
     * 测试统计类
     */
    public static class TestStatistics {
        private final int someIpTests;
        private final int doIpTests;
        private final int tsnTests;
        private final int failedTests;
        
        public TestStatistics(int someIpTests, int doIpTests, int tsnTests, int failedTests) {
            this.someIpTests = someIpTests;
            this.doIpTests = doIpTests;
            this.tsnTests = tsnTests;
            this.failedTests = failedTests;
        }
        
        public int getSomeIpTests() { return someIpTests; }
        public int getDoIpTests() { return doIpTests; }
        public int getTsnTests() { return tsnTests; }
        public int getFailedTests() { return failedTests; }
        public int getTotalTests() { return someIpTests + doIpTests + tsnTests; }
        public int getPassedTests() { return getTotalTests() - failedTests; }
    }
}


