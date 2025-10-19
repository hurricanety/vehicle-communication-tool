package com.vehicle.communication.protocol;

import com.vehicle.communication.config.CommunicationConfig;
import com.vehicle.communication.config.TsnConfig;
import com.vehicle.communication.message.Message;
import com.vehicle.communication.message.serialization.TsnMessageSerializer;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * TSN协议处理器实现
 * TSN (Time-Sensitive Networking) 是用于时间敏感通信的以太网扩展
 */
@Component("tsn")
public class TsnProtocolHandler implements ProtocolHandler {
    private static final Logger logger = LoggerFactory.getLogger(TsnProtocolHandler.class);
    private static final String PROTOCOL_TYPE = "TSN";
    
    private TsnConfig config;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;
    private Channel clientChannel;
    private final List<MessageListener> listeners = new ArrayList<>();
    private final ConcurrentMap<String, CompletableFuture<Message>> requestMap = new ConcurrentHashMap<>();
    private final AtomicInteger sequenceNumber = new AtomicInteger(0);
    private boolean running = false;
    
    @Autowired
    private TsnMessageSerializer messageSerializer;
    
    @Override
    public void initialize(CommunicationConfig config) {
        if (!(config instanceof TsnConfig)) {
            throw new IllegalArgumentException("Config must be TsnConfig");
        }
        this.config = (TsnConfig) config;
        logger.info("Initialized TSN protocol handler with config: {}", config.getName());
    }
    
    @Override
    public synchronized void start() {
        if (running) {
            logger.warn("TSN protocol handler is already running");
            return;
        }
        
        try {
            bossGroup = new NioEventLoopGroup(1);
            workerGroup = new NioEventLoopGroup();
            
            // 启动服务器模式（接收请求）
            startServer();
            
            // 如果配置了ECU IP，则启动客户端模式（发送请求）
            if (config.getEcuIp() != null && !config.getEcuIp().isEmpty()) {
                startClient();
            }
            
            running = true;
            logger.info("TSN protocol handler started successfully on port: {}", config.getPort());
        } catch (Exception e) {
            logger.error("Failed to start TSN protocol handler", e);
            stop();
            throw new RuntimeException("Failed to start TSN protocol handler", e);
        }
    }
    
    private void startServer() throws InterruptedException {
        ServerBootstrap bootstrap = new ServerBootstrap();
        bootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ch.pipeline().addLast(new TsnMessageHandler());
                    }
                })
                .option(ChannelOption.SO_BACKLOG, 128)
                .childOption(ChannelOption.SO_KEEPALIVE, true);
        
        // TSN特有配置：启用优先级队列
        bootstrap.childOption(ChannelOption.IP_TOS, (config.getPriority() << 5) & 0xE0);
        
        serverChannel = bootstrap.bind(config.getPort()).sync().channel();
        logger.info("TSN server started on port: {}", config.getPort());
    }
    
    private void startClient() throws InterruptedException {
        Bootstrap bootstrap = new Bootstrap();
        bootstrap.group(workerGroup)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .option(ChannelOption.IP_TOS, (config.getPriority() << 5) & 0xE0) // TSN优先级设置
                .handler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ch.pipeline().addLast(new TsnMessageHandler());
                    }
                });
        
        ChannelFuture future = bootstrap.connect(config.getEcuIp(), config.getPort()).sync();
        clientChannel = future.channel();
        logger.info("TSN client connected to: {}:{}", config.getEcuIp(), config.getPort());
        
        // 配置TSN流参数
        configureTsnFlow();
    }
    
    private void configureTsnFlow() {
        // 配置TSN流参数
        logger.info("Configuring TSN flow: streamId={}, priority={}, deadline={}ns",
                config.getStreamId(), config.getPriority(), config.getDeadline());
        
        // 在实际环境中，这里应该调用底层网络接口来配置TSN参数
        // 例如：带宽预留、时间同步、优先级等
    }
    
    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        
        try {
            if (clientChannel != null) {
                clientChannel.close().sync();
            }
            if (serverChannel != null) {
                serverChannel.close().sync();
            }
            if (workerGroup != null) {
                workerGroup.shutdownGracefully();
            }
            if (bossGroup != null) {
                bossGroup.shutdownGracefully();
            }
            running = false;
            requestMap.clear();
            logger.info("TSN protocol handler stopped");
        } catch (Exception e) {
            logger.error("Failed to stop TSN protocol handler", e);
        }
    }
    
    @Override
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        
        try {
            if (!isConnected()) {
                logger.error("TSN not connected, cannot send message");
                future.completeExceptionally(new IllegalStateException("TSN not connected"));
                return future;
            }
            
            // 设置TSN特定参数
            int seqNum = sequenceNumber.incrementAndGet();
            message.setProtocolParam("sequenceNumber", seqNum);
            message.setProtocolParam("priority", config.getPriority());
            message.setProtocolParam("streamId", config.getStreamId());
            message.setProtocolParam("deadline", config.getDeadline());
            
            // 生成请求ID并存储future
            String requestId = generateRequestId(message);
            message.setCorrelationId(requestId);
            requestMap.put(requestId, future);
            
            // 设置源地址和目标地址
            if (message.getSource() == null || message.getSource().isEmpty()) {
                message.setSource("TSN_CLIENT");
            }
            if (message.getDestination() == null || message.getDestination().isEmpty()) {
                message.setDestination(config.getEcuIp() != null ? config.getEcuIp() : "ECU");
            }
            
            // 使用TSN专用序列化器序列化消息
            byte[] serializedMessage = messageSerializer.serialize(message);
            
            // 创建时间敏感的消息发送
            ChannelFutureListener listener = createTimeSensitiveListener(message, requestId, future);
            
            // 发送消息
            clientChannel.writeAndFlush(Unpooled.wrappedBuffer(serializedMessage))
                    .addListener(listener);
            
        } catch (Exception e) {
            logger.error("Error sending TSN message", e);
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    private ChannelFutureListener createTimeSensitiveListener(Message message, String requestId, CompletableFuture<Message> future) {
        return (ChannelFuture cf) -> {
            if (cf.isSuccess()) {
                message.setStatus(Message.MessageStatus.SENT);
                notifyMessageSent(message);
                
                // TSN消息通常有严格的时间要求，设置较短的超时
                long deadline = message.getProtocolParam("deadline", Long.class, 1000L);
                workerGroup.schedule(() -> {
                    CompletableFuture<Message> timeoutFuture = requestMap.remove(requestId);
                    if (timeoutFuture != null) {
                        logger.warn("TSN message timeout: {}", requestId);
                        message.setStatus(Message.MessageStatus.TIMEOUT);
                        timeoutFuture.completeExceptionally(new RuntimeException("TSN message deadline missed"));
                    }
                }, deadline, java.util.concurrent.TimeUnit.MILLISECONDS);
            } else {
                requestMap.remove(requestId);
                logger.error("Failed to send TSN message", cf.cause());
                future.completeExceptionally(cf.cause());
            }
        };
    }
    
    @Override
    public void receiveMessage(Message message) {
        try {
            message.setDirection(Message.MessageDirection.INBOUND);
            message.setStatus(Message.MessageStatus.RECEIVED);
            
            // 处理接收到的消息
            logger.debug("Received TSN message: {}, streamId: {}, priority: {}",
                    message.getMessageId(), 
                    message.getProtocolParam("streamId"),
                    message.getProtocolParam("priority"));
            
            // 检查是否在截止时间内收到
            checkDeadlineCompliance(message);
            
            // 检查是否是对某个请求的响应
            String correlationId = message.getCorrelationId();
            if (correlationId != null && !correlationId.isEmpty()) {
                CompletableFuture<Message> future = requestMap.remove(correlationId);
                if (future != null) {
                    future.complete(message);
                }
            }
            
            // 通知监听器
            notifyMessageReceived(message);
            message.setStatus(Message.MessageStatus.PROCESSED);
            
        } catch (Exception e) {
            logger.error("Error processing received TSN message", e);
            message.setStatus(Message.MessageStatus.ERROR);
        }
    }
    
    private void checkDeadlineCompliance(Message message) {
        // 在实际应用中，这里应该检查消息是否在截止时间内到达
        // 可以通过时间戳比较来实现
        Long timestampNanos = message.getProtocolParam("timestampNanos", Long.class);
        Long deadline = message.getProtocolParam("deadline", Long.class, 1000L);
        
        if (timestampNanos != null && deadline != null) {
            long currentTimeNanos = System.nanoTime();
            long latency = currentTimeNanos - timestampNanos;
            long deadlineNanos = deadline * 1_000_000; // 转换为纳秒
            
            if (latency > deadlineNanos) {
                logger.warn("TSN message missed deadline! Latency: {}ns, Deadline: {}ns", latency, deadlineNanos);
                message.setProtocolParam("deadlineMissed", true);
            } else {
                message.setProtocolParam("deadlineMissed", false);
                message.setProtocolParam("latency", latency);
            }
        }
    }
    
    @Override
    public void registerMessageListener(MessageListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
            logger.info("Registered message listener: {}", listener.getClass().getSimpleName());
        }
    }
    
    @Override
    public String getProtocolType() {
        return PROTOCOL_TYPE;
    }
    
    @Override
    public boolean isConnected() {
        return running && clientChannel != null && clientChannel.isActive();
    }
    
    private String generateRequestId(Message message) {
        return String.format("TSN-%s-%d-%d",
                config.getStreamId(),
                sequenceNumber.get(),
                System.currentTimeMillis());
    }
    
    private void notifyMessageReceived(Message message) {
        listeners.forEach(listener -> {
            try {
                listener.onMessageReceived(message);
            } catch (Exception e) {
                logger.error("Error notifying message listener", e);
            }
        });
    }
    
    private void notifyMessageSent(Message message) {
        listeners.forEach(listener -> {
            try {
                listener.onMessageSent(message);
            } catch (Exception e) {
                logger.error("Error notifying message listener", e);
            }
        });
    }
    
    /**
     * Netty消息处理器
     */
    private class TsnMessageHandler extends ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            ByteBuf buffer = (ByteBuf) msg;
            try {
                // 读取所有可用字节
                byte[] data = new byte[buffer.readableBytes()];
                buffer.readBytes(data);
                
                // 使用TSN专用序列化器反序列化消息
                Message message = messageSerializer.deserialize(data);
                
                // 处理消息
                receiveMessage(message);
                
            } catch (Exception e) {
                logger.error("Error reading TSN message", e);
                notifyError(e);
            } finally {
                buffer.release();
            }
        }
        
        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            logger.error("TSN protocol error", cause);
            notifyError((Exception) cause);
            ctx.close();
        }
        
        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            logger.info("TSN channel activated: {}", ctx.channel().remoteAddress());
        }
        
        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            logger.info("TSN channel inactivated: {}", ctx.channel().remoteAddress());
            
            // 通知所有等待中的请求超时
            requestMap.forEach((key, future) -> {
                if (!future.isDone()) {
                    future.completeExceptionally(new RuntimeException("TSN connection closed"));
                }
            });
            requestMap.clear();
        }
    }
    
    private void notifyError(Exception e) {
        listeners.forEach(listener -> {
            try {
                listener.onError(e);
            } catch (Exception ex) {
                logger.error("Error notifying error listener", ex);
            }
        });
    }
    
    // 辅助方法：创建Unpooled实例
    private ByteBuf Unpooled.wrappedBuffer(byte[] data) {
        return io.netty.buffer.Unpooled.wrappedBuffer(data);
    }
}