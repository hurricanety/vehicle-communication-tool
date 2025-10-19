package com.vehicle.communication.message;

import com.vehicle.communication.config.RoutingConfig;
import com.vehicle.communication.protocol.ProtocolConversionService;
import com.vehicle.communication.protocol.ProtocolHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ContextConfiguration;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 高级消息路由器集成测试
 */
@SpringBootTest
@ContextConfiguration(classes = {AdvancedMessageRouter.class, ProtocolConversionService.class})
public class AdvancedMessageRouterIntegrationTest {

    @Autowired
    private AdvancedMessageRouter advancedMessageRouter;
    
    @Autowired
    private ProtocolConversionService protocolConversionService;
    
    @MockBean
    private Map<String, ProtocolHandler> protocolHandlers;
    
    @Mock
    private ProtocolHandler doIpHandler;
    
    @Mock
    private ProtocolHandler someIpHandler;
    
    @Mock
    private ProtocolHandler ddsHandler;
    
    @Mock
    private ProtocolHandler tsnHandler;
    
    @BeforeEach
    public void setup() {
        // 重置模拟对象
        MockitoAnnotations.openMocks(this);
        
        // 配置模拟协议处理器
        when(doIpHandler.getProtocolType()).thenReturn("DO_IP");
        when(doIpHandler.isConnected()).thenReturn(true);
        
        when(someIpHandler.getProtocolType()).thenReturn("SOME_IP");
        when(someIpHandler.isConnected()).thenReturn(true);
        
        when(ddsHandler.getProtocolType()).thenReturn("DDS");
        when(ddsHandler.isConnected()).thenReturn(true);
        
        when(tsnHandler.getProtocolType()).thenReturn("TSN");
        when(tsnHandler.isConnected()).thenReturn(true);
        
        // 设置协议处理器映射
        Map<String, ProtocolHandler> handlers = new HashMap<>();
        handlers.put("doIp", doIpHandler);
        handlers.put("someIp", someIpHandler);
        handlers.put("dds", ddsHandler);
        handlers.put("tsn", tsnHandler);
        
        // 替换Spring管理的协议处理器映射
        protocolHandlers.clear();
        protocolHandlers.putAll(handlers);
        
        // 确保路由器已停止
        if (advancedMessageRouter.isRunning()) {
            advancedMessageRouter.stop();
        }
    }
    
    @Test
    public void testRouterInitialization() {
        // 测试路由器初始化是否成功
        assertNotNull(advancedMessageRouter, "AdvancedMessageRouter should be initialized");
        assertNotNull(protocolConversionService, "ProtocolConversionService should be initialized");
        
        // 检查路由规则
        Map<String, Object> stats = advancedMessageRouter.getRoutingStats();
        assertTrue(stats.containsKey("activeRules"), "Stats should contain activeRules");
        
        System.out.println("Router stats: " + stats);
    }
    
    @Test
    public void testRouterStartAndStop() {
        // 测试启动路由器
        advancedMessageRouter.start();
        assertTrue(advancedMessageRouter.isRunning(), "Router should be running after start");
        
        // 测试停止路由器
        advancedMessageRouter.stop();
        assertFalse(advancedMessageRouter.isRunning(), "Router should not be running after stop");
    }
    
    @Test
    public void testDiagnosticMessageRouting() throws Exception {
        // 启动路由器
        advancedMessageRouter.start();
        
        try {
            // 创建诊断消息
            Message diagnosticMessage = createDiagnosticMessage();
            
            // 捕获异步操作
            CountDownLatch latch = new CountDownLatch(1);
            doAnswer(invocation -> {
                Message msg = invocation.getArgument(0);
                assertEquals("DO_IP", msg.getProtocolType(), "Diagnostic message should be routed to DO_IP");
                latch.countDown();
                return null;
            }).when(doIpHandler).receiveMessage(any(Message.class));
            
            // 发送消息
            CompletableFuture<Message> future = advancedMessageRouter.sendMessage(diagnosticMessage);
            Message result = future.get(2, TimeUnit.SECONDS);
            
            // 等待异步处理完成
            boolean completed = latch.await(2, TimeUnit.SECONDS);
            assertTrue(completed, "Diagnostic message should be processed within timeout");
            
            // 验证消息处理
            verify(doIpHandler, atLeastOnce()).receiveMessage(any(Message.class));
        } finally {
            advancedMessageRouter.stop();
        }
    }
    
    @Test
    public void testTimeSensitiveMessageRouting() throws Exception {
        // 启动路由器
        advancedMessageRouter.start();
        
        try {
            // 创建时间敏感消息
            Message timeSensitiveMessage = createTimeSensitiveMessage();
            
            // 捕获异步操作
            CountDownLatch latch = new CountDownLatch(1);
            doAnswer(invocation -> {
                Message msg = invocation.getArgument(0);
                assertEquals("TSN", msg.getProtocolType(), "Time-sensitive message should be routed to TSN");
                latch.countDown();
                return null;
            }).when(tsnHandler).receiveMessage(any(Message.class));
            
            // 发送消息
            CompletableFuture<Message> future = advancedMessageRouter.sendMessage(timeSensitiveMessage);
            Message result = future.get(2, TimeUnit.SECONDS);
            
            // 等待异步处理完成
            boolean completed = latch.await(2, TimeUnit.SECONDS);
            assertTrue(completed, "Time-sensitive message should be processed within timeout");
            
            // 验证消息处理
            verify(tsnHandler, atLeastOnce()).receiveMessage(any(Message.class));
        } finally {
            advancedMessageRouter.stop();
        }
    }
    
    @Test
    public void testEventMessageRouting() throws Exception {
        // 启动路由器
        advancedMessageRouter.start();
        
        try {
            // 创建事件消息
            Message eventMessage = createEventMessage();
            
            // 捕获异步操作
            CountDownLatch latch = new CountDownLatch(1);
            doAnswer(invocation -> {
                Message msg = invocation.getArgument(0);
                assertEquals("DDS", msg.getProtocolType(), "Event message should be routed to DDS");
                latch.countDown();
                return null;
            }).when(ddsHandler).receiveMessage(any(Message.class));
            
            // 发送消息
            CompletableFuture<Message> future = advancedMessageRouter.sendMessage(eventMessage);
            Message result = future.get(2, TimeUnit.SECONDS);
            
            // 等待异步处理完成
            boolean completed = latch.await(2, TimeUnit.SECONDS);
            assertTrue(completed, "Event message should be processed within timeout");
            
            // 验证消息处理
            verify(ddsHandler, atLeastOnce()).receiveMessage(any(Message.class));
        } finally {
            advancedMessageRouter.stop();
        }
    }
    
    @Test
    public void testProtocolConversion() {
        // 测试协议转换功能
        Message sourceMessage = new Message();
        sourceMessage.setMessageId("test-msg-001");
        sourceMessage.setProtocolType("SOME_IP");
        sourceMessage.setServiceId(0x1234);
        sourceMessage.setInstanceId(1);
        sourceMessage.setMethodId(0x5678);
        
        // 转换到DoIP
        Message convertedMessage = protocolConversionService.convertProtocol(sourceMessage, "DO_IP");
        assertNotNull(convertedMessage);
        assertEquals("DO_IP", convertedMessage.getProtocolType());
        assertEquals(0x1234, convertedMessage.getServiceId());
        assertTrue(convertedMessage.hasProtocolParam("sourceAddress"));
        assertTrue(convertedMessage.hasProtocolParam("targetAddress"));
        
        // 转换到TSN
        convertedMessage = protocolConversionService.convertProtocol(sourceMessage, "TSN");
        assertNotNull(convertedMessage);
        assertEquals("TSN", convertedMessage.getProtocolType());
        assertTrue(convertedMessage.hasProtocolParam("streamId"));
        assertTrue(convertedMessage.hasProtocolParam("priority"));
        
        // 转换到DDS
        convertedMessage = protocolConversionService.convertProtocol(sourceMessage, "DDS");
        assertNotNull(convertedMessage);
        assertEquals("DDS", convertedMessage.getProtocolType());
        assertTrue(convertedMessage.hasProtocolParam("topic"));
    }
    
    @Test
    public void testFailoverMechanism() throws Exception {
        // 模拟TSN处理器断开连接
        when(tsnHandler.isConnected()).thenReturn(false);
        
        // 启动路由器
        advancedMessageRouter.start();
        
        try {
            // 创建时间敏感消息
            Message timeSensitiveMessage = createTimeSensitiveMessage();
            
            // 捕获异步操作 - 应该故障转移到SOME/IP
            CountDownLatch latch = new CountDownLatch(1);
            doAnswer(invocation -> {
                Message msg = invocation.getArgument(0);
                assertEquals("SOME_IP", msg.getProtocolType(), 
                           "Message should failover to SOME/IP when TSN is not available");
                latch.countDown();
                return null;
            }).when(someIpHandler).receiveMessage(any(Message.class));
            
            // 发送消息
            CompletableFuture<Message> future = advancedMessageRouter.sendMessage(timeSensitiveMessage);
            Message result = future.get(2, TimeUnit.SECONDS);
            
            // 等待异步处理完成
            boolean completed = latch.await(2, TimeUnit.SECONDS);
            assertTrue(completed, "Failover should complete within timeout");
            
            // 验证消息处理
            verify(someIpHandler, atLeastOnce()).receiveMessage(any(Message.class));
            verify(tsnHandler, never()).receiveMessage(any(Message.class));
        } finally {
            advancedMessageRouter.stop();
        }
    }
    
    @Test
    public void testLoadBalancing() throws Exception {
        // 启动路由器
        advancedMessageRouter.start();
        
        try {
            // 创建需要负载均衡的消息
            Message message1 = createLoadBalancedMessage();
            Message message2 = createLoadBalancedMessage();
            message2.setMessageId("load-balance-002");
            
            // 计数每个处理器被调用的次数
            CountDownLatch latch = new CountDownLatch(2);
            Map<String, Integer> handlerCalls = new HashMap<>();
            
            doAnswer(invocation -> {
                handlerCalls.compute("DO_IP", (k, v) -> (v == null) ? 1 : v + 1);
                latch.countDown();
                return null;
            }).when(doIpHandler).receiveMessage(any(Message.class));
            
            doAnswer(invocation -> {
                handlerCalls.compute("SOME_IP", (k, v) -> (v == null) ? 1 : v + 1);
                latch.countDown();
                return null;
            }).when(someIpHandler).receiveMessage(any(Message.class));
            
            // 发送两条消息
            advancedMessageRouter.sendMessage(message1);
            advancedMessageRouter.sendMessage(message2);
            
            // 等待处理完成
            boolean completed = latch.await(3, TimeUnit.SECONDS);
            assertTrue(completed, "Load balancing should complete within timeout");
            
            // 验证负载均衡（消息应该分布到不同的处理器）
            System.out.println("Handler calls: " + handlerCalls);
            assertTrue(handlerCalls.size() >= 2, "Messages should be distributed to multiple handlers");
        } finally {
            advancedMessageRouter.stop();
        }
    }
    
    // 辅助方法：创建诊断消息
    private Message createDiagnosticMessage() {
        Message message = new Message();
        message.setMessageId("diag-msg-001");
        message.setProtocolType("SOME_IP"); // 源协议
        message.setServiceId(0x8001); // 诊断服务ID
        message.setInstanceId(1);
        message.setMethodId(0x10);
        message.setSource("192.168.1.100");
        message.setDestination("192.168.1.200");
        message.setProtocolParam("diagnosticSession", true);
        return message;
    }
    
    // 辅助方法：创建时间敏感消息
    private Message createTimeSensitiveMessage() {
        Message message = new Message();
        message.setMessageId("time-msg-001");
        message.setProtocolType("SOME_IP"); // 源协议
        message.setServiceId(0x3100); // 实时服务ID范围
        message.setInstanceId(1);
        message.setMethodId(0x01);
        message.setSource("192.168.1.100");
        message.setDestination("192.168.1.200");
        message.setProtocolParam("timeSensitive", true);
        message.setProtocolParam("deadline", 5000000L); // 5ms
        return message;
    }
    
    // 辅助方法：创建事件消息
    private Message createEventMessage() {
        Message message = new Message();
        message.setMessageId("event-msg-001");
        message.setProtocolType("SOME_IP"); // 源协议
        message.setType(Message.MessageType.EVENT);
        message.setServiceId(0x1000);
        message.setInstanceId(1);
        message.setMethodId(0x8001); // 事件方法ID范围
        message.setSource("192.168.1.100");
        message.setProtocolParam("event", true);
        return message;
    }
    
    // 辅助方法：创建需要负载均衡的消息
    private Message createLoadBalancedMessage() {
        Message message = new Message();
        message.setMessageId("load-balance-001");
        message.setProtocolType("SOME_IP");
        message.setServiceId(0x5000);
        message.setInstanceId(1);
        message.setMethodId(0x01);
        message.setSource("192.168.1.100");
        message.setDestination("192.168.1.200");
        
        // 设置多个可能的目标协议
        message.setProtocolParam("requiredFeatures", java.util.Arrays.asList("reliability", "publish_subscribe"));
        
        return message;
    }
}