package com.vehicle.communication.message;

import com.vehicle.communication.protocol.ProtocolHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 消息路由引擎
 */
@Component
public class MessageRouter {
    private static final Logger logger = LoggerFactory.getLogger(MessageRouter.class);
    
    private final Map<String, ProtocolHandler> protocolHandlers;
    private final MessageQueue inboundQueue;
    private final MessageQueue outboundQueue;
    private final ExecutorService inboundExecutor;
    private final ExecutorService outboundExecutor;
    private final AtomicInteger threadCounter = new AtomicInteger(0);
    private boolean running = false;

    @Autowired
    public MessageRouter(Map<String, ProtocolHandler> protocolHandlers) {
        this.protocolHandlers = protocolHandlers;
        this.inboundQueue = new BlockingMessageQueue(new LinkedBlockingQueue<>(10000));
        this.outboundQueue = new BlockingMessageQueue(new LinkedBlockingQueue<>(10000));
        
        // 创建线程池
        this.inboundExecutor = new ThreadPoolExecutor(
                4, 8, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1000),
                r -> new Thread(r, "message-inbound-" + threadCounter.incrementAndGet()),
                new ThreadPoolExecutor.CallerRunsPolicy());
        
        this.outboundExecutor = new ThreadPoolExecutor(
                4, 8, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1000),
                r -> new Thread(r, "message-outbound-" + threadCounter.incrementAndGet()),
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    /**
     * 启动消息路由引擎
     */
    public synchronized void start() {
        if (running) {
            logger.warn("Message router is already running");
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
        logger.info("Message router started successfully");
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
        
        try {
            inboundExecutor.awaitTermination(5, TimeUnit.SECONDS);
            outboundExecutor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            logger.warn("Interrupted while waiting for thread pools to terminate");
        }
        
        running = false;
        logger.info("Message router stopped");
    }

    /**
     * 发送消息
     */
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        
        try {
            outboundQueue.enqueue(message);
            future.complete(message);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.completeExceptionally(e);
        } catch (Exception e) {
            future.completeExceptionally(e);
        }
        
        return future;
    }

    /**
     * 处理入站消息
     */
    private void processInboundMessages() {
        while (running) {
            try {
                Message message = inboundQueue.dequeue(1, TimeUnit.SECONDS);
                if (message != null) {
                    handleInboundMessage(message);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                logger.error("Error processing inbound message", e);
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
                    handleOutboundMessage(message);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                logger.error("Error processing outbound message", e);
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
            
            // 根据协议类型路由到相应的处理器
            ProtocolHandler handler = protocolHandlers.get(message.getProtocolType());
            if (handler != null) {
                handler.receiveMessage(message);
            } else {
                logger.warn("No protocol handler found for: {}", message.getProtocolType());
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
            
            // 根据协议类型路由到相应的处理器
            ProtocolHandler handler = protocolHandlers.get(message.getProtocolType());
            if (handler != null) {
                handler.sendMessage(message);
                message.setStatus(Message.MessageStatus.SENT);
            } else {
                logger.warn("No protocol handler found for: {}", message.getProtocolType());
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
        logger.info("Message {}: {} {} -> {} Status: {}",
                message.getMessageId(),
                message.getDirection(),
                message.getSource(),
                message.getDestination(),
                message.getStatus());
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
     * 是否正在运行
     */
    public boolean isRunning() {
        return running;
    }
}