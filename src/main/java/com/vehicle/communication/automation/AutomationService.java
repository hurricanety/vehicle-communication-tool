package com.vehicle.communication.automation;

import com.vehicle.communication.message.Message;
import com.vehicle.communication.message.MessageRouter;
import com.vehicle.communication.config.CommunicationConfig;
import com.vehicle.communication.config.ConfigManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;

/**
 * 自动化服务，提供脚本调用的API接口
 */
@Service
public class AutomationService {
    private static final Logger logger = LoggerFactory.getLogger(AutomationService.class);
    
    @Autowired
    private MessageRouter messageRouter;
    
    @Autowired
    private ConfigManager configManager;
    
    // 等待响应的消息映射
    private final ConcurrentHashMap<String, CompletableFuture<Message>> pendingResponses = new ConcurrentHashMap<>();
    
    // 消息历史记录
    private final ConcurrentLinkedQueue<Message> messageHistory = new ConcurrentLinkedQueue<>();
    private final int maxHistorySize = 10000;
    
    // 断言结果
    private final List<AssertionResult> assertionResults = new CopyOnWriteArrayList<>();

    /**
     * 发送消息并等待响应
     */
    public Message sendAndWait(Message message, long timeoutMs) throws TimeoutException, InterruptedException {
        String messageId = message.getMessageId();
        CompletableFuture<Message> future = new CompletableFuture<>();
        pendingResponses.put(messageId, future);
        
        try {
            // 发送消息
            messageRouter.sendMessage(message);
            logger.info("Sent message {}, waiting for response with timeout {}ms", messageId, timeoutMs);
            
            // 等待响应
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            logger.warn("Timeout waiting for response to message {}", messageId);
            throw new TimeoutException("Timeout waiting for response: " + messageId);
        } catch (Exception e) {
            logger.error("Error in sendAndWait for message {}", messageId, e);
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new RuntimeException("Error sending message", e);
        } finally {
            pendingResponses.remove(messageId);
        }
    }

    /**
     * 发送消息（不等待响应）
     */
    public void send(Message message) {
        messageRouter.sendMessage(message);
        recordMessage(message);
    }

    /**
     * 记录消息到历史
     */
    public void recordMessage(Message message) {
        messageHistory.add(message);
        // 保持历史记录大小限制
        while (messageHistory.size() > maxHistorySize) {
            messageHistory.poll();
        }
    }

    /**
     * 处理接收到的响应消息
     */
    public void onResponseReceived(Message response) {
        String correlationId = response.getCorrelationId();
        if (correlationId != null && pendingResponses.containsKey(correlationId)) {
            CompletableFuture<Message> future = pendingResponses.get(correlationId);
            future.complete(response);
        }
        recordMessage(response);
    }

    /**
     * 断言消息是否符合条件
     */
    public boolean assertMessage(Predicate<Message> condition, String description) {
        boolean result = condition.test(null); // 这里需要根据实际情况实现
        AssertionResult assertionResult = new AssertionResult(
                description,
                result,
                new Date()
        );
        assertionResults.add(assertionResult);
        
        if (result) {
            logger.info("Assertion passed: {}", description);
        } else {
            logger.error("Assertion failed: {}", description);
        }
        
        return result;
    }

    /**
     * 等待直到条件满足或超时
     */
    public boolean waitUntil(Predicate<Void> condition, long timeoutMs) throws InterruptedException {
        long startTime = System.currentTimeMillis();
        long remainingTime = timeoutMs;
        
        while (remainingTime > 0) {
            if (condition.test(null)) {
                return true;
            }
            
            Thread.sleep(100); // 轮询间隔
            remainingTime = timeoutMs - (System.currentTimeMillis() - startTime);
        }
        
        return false;
    }

    /**
     * 加载配置
     */
    public CommunicationConfig loadConfig(String configName) {
        return configManager.getConfig(configName);
    }

    /**
     * 创建SOME/IP消息
     */
    public Message createSomeIpMessage(String serviceId, String instanceId, String methodId, byte[] payload) {
        Message message = new Message();
        message.setProtocolType("SOME_IP");
        message.setServiceId(Long.parseLong(serviceId, 16));
        message.setInstanceId(Long.parseLong(instanceId, 16));
        message.setMethodId(Long.parseLong(methodId, 16));
        message.setPayload(payload);
        return message;
    }

    /**
     * 创建DDS消息
     */
    public Message createDdsMessage(String topicName, byte[] payload) {
        Message message = new Message();
        message.setProtocolType("DDS");
        message.setTopicName(topicName);
        message.setPayload(payload);
        return message;
    }

    /**
     * 开始录制消息
     */
    public void startRecording(String recordingName) {
        // TODO: 实现消息录制功能
        logger.info("Started recording: {}", recordingName);
    }

    /**
     * 停止录制消息
     */
    public void stopRecording() {
        // TODO: 实现消息录制停止功能
        logger.info("Stopped recording");
    }

    /**
     * 回放录制的消息
     */
    public void replayRecording(String recordingName) {
        // TODO: 实现消息回放功能
        logger.info("Replaying recording: {}", recordingName);
    }

    /**
     * 获取消息历史
     */
    public List<Message> getMessageHistory() {
        return new ArrayList<>(messageHistory);
    }

    /**
     * 清除消息历史
     */
    public void clearMessageHistory() {
        messageHistory.clear();
    }

    /**
     * 获取断言结果
     */
    public List<AssertionResult> getAssertionResults() {
        return assertionResults;
    }

    /**
     * 清除断言结果
     */
    public void clearAssertionResults() {
        assertionResults.clear();
    }

    /**
     * 获取断言统计
     */
    public AssertionStats getAssertionStats() {
        long passed = assertionResults.stream().filter(AssertionResult::isPassed).count();
        long failed = assertionResults.size() - passed;
        
        return new AssertionStats(
                assertionResults.size(),
                passed,
                failed
        );
    }

    /**
     * 断言结果类
     */
    public static class AssertionResult {
        private final String description;
        private final boolean passed;
        private final Date timestamp;

        public AssertionResult(String description, boolean passed, Date timestamp) {
            this.description = description;
            this.passed = passed;
            this.timestamp = timestamp;
        }

        // Getters
        public String getDescription() {
            return description;
        }

        public boolean isPassed() {
            return passed;
        }

        public Date getTimestamp() {
            return timestamp;
        }
    }

    /**
     * 断言统计类
     */
    public static class AssertionStats {
        private final long total;
        private final long passed;
        private final long failed;

        public AssertionStats(long total, long passed, long failed) {
            this.total = total;
            this.passed = passed;
            this.failed = failed;
        }

        // Getters
        public long getTotal() {
            return total;
        }

        public long getPassed() {
            return passed;
        }

        public long getFailed() {
            return failed;
        }

        public double getPassRate() {
            return total > 0 ? (double) passed / total * 100 : 100;
        }
    }
}