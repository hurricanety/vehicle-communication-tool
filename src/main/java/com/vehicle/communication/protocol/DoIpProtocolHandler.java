package com.vehicle.communication.protocol;

import com.vehicle.communication.config.CommunicationConfig;
import com.vehicle.communication.config.DoIpConfig;
import com.vehicle.communication.message.Message;
import com.vehicle.communication.message.serialization.DoIpMessageSerializer;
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
 * DoIP协议处理器实现
 * DoIP (Diagnostics over Internet Protocol) 是用于车辆诊断通信的协议
 */
@Component("doIp")
public class DoIpProtocolHandler implements ProtocolHandler {
    private static final Logger logger = LoggerFactory.getLogger(DoIpProtocolHandler.class);
    private static final String PROTOCOL_TYPE = "DO_IP";
    
    private DoIpConfig config;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;
    private Channel clientChannel;
    private final List<MessageListener> listeners = new ArrayList<>();
    private final ConcurrentMap<String, CompletableFuture<Message>> requestMap = new ConcurrentHashMap<>();
    private final AtomicInteger sequenceNumber = new AtomicInteger(0);
    private boolean running = false;
    
    @Autowired
    private DoIpMessageSerializer messageSerializer;
    
    @Override
    public void initialize(CommunicationConfig config) {
        if (!(config instanceof DoIpConfig)) {
            throw new IllegalArgumentException("Config must be DoIpConfig");
        }
        this.config = (DoIpConfig) config;
        logger.info("Initialized DoIP protocol handler with config: {}", config.getName());
    }
    
    @Override
    public synchronized void start() {
        if (running) {
            logger.warn("DoIP protocol handler is already running");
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
            logger.info("DoIP protocol handler started successfully on port: {}", config.getPort());
        } catch (Exception e) {
            logger.error("Failed to start DoIP protocol handler", e);
            stop();
            throw new RuntimeException("Failed to start DoIP protocol handler", e);
        }
    }
    
    private void startServer() throws InterruptedException {
        ServerBootstrap bootstrap = new ServerBootstrap();
        bootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ch.pipeline().addLast(new DoIpMessageHandler());
                    }
                })
                .option(ChannelOption.SO_BACKLOG, 128)
                .childOption(ChannelOption.SO_KEEPALIVE, true);
        
        serverChannel = bootstrap.bind(config.getPort()).sync().channel();
        logger.info("DoIP server started on port: {}", config.getPort());
    }
    
    private void startClient() throws InterruptedException {
        Bootstrap bootstrap = new Bootstrap();
        bootstrap.group(workerGroup)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .handler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ch.pipeline().addLast(new DoIpMessageHandler());
                    }
                });
        
        ChannelFuture future = bootstrap.connect(config.getEcuIp(), config.getPort()).sync();
        clientChannel = future.channel();
        logger.info("DoIP client connected to: {}:{}", config.getEcuIp(), config.getPort());
        
        // 启动心跳检测（如果配置了）
        if (config.getAliveCheckInterval() > 0) {
            startHeartbeatCheck();
        }
    }
    
    private void startHeartbeatCheck() {
        workerGroup.scheduleAtFixedRate(() -> {
            if (isConnected()) {
                try {
                    // 发送DoIP车辆标识请求作为心跳
                    Message heartbeat = new Message();
                    heartbeat.setMessageId(System.currentTimeMillis());
                    heartbeat.setServiceId(0x0001); // 车辆标识请求服务ID
                    heartbeat.setInstanceId(0);
                    heartbeat.setMethodId(0);
                    
                    sendHeartbeat(heartbeat);
                } catch (Exception e) {
                    logger.warn("Failed to send DoIP heartbeat", e);
                }
            }
        }, config.getAliveCheckInterval(), config.getAliveCheckInterval(), java.util.concurrent.TimeUnit.MILLISECONDS);
    }
    
    private void sendHeartbeat(Message message) {
        // 心跳消息处理逻辑
        if (clientChannel != null && clientChannel.isActive()) {
            byte[] data = messageSerializer.serialize(message);
            clientChannel.writeAndFlush(Unpooled.wrappedBuffer(data));
        }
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
            logger.info("DoIP protocol handler stopped");
        } catch (Exception e) {
            logger.error("Failed to stop DoIP protocol handler", e);
        }
    }
    
    @Override
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        
        try {
            if (!isConnected()) {
                logger.error("DoIP not connected, cannot send message");
                future.completeExceptionally(new IllegalStateException("DoIP not connected"));
                return future;
            }
            
            // 生成请求ID并存储future
            String requestId = generateRequestId(message);
            message.setCorrelationId(requestId);
            requestMap.put(requestId, future);
            
            // 设置源地址和目标地址
            if (message.getSource() == null || message.getSource().isEmpty()) {
                message.setSource(config.getSourceAddress() != null ? config.getSourceAddress() : "DoIP_CLIENT");
            }
            if (message.getDestination() == null || message.getDestination().isEmpty()) {
                message.setDestination(config.getTargetAddress() != null ? config.getTargetAddress() : "ECU");
            }
            
            // 使用DoIP专用序列化器序列化消息
            byte[] serializedMessage = messageSerializer.serialize(message);
            
            // 发送消息
            clientChannel.writeAndFlush(Unpooled.wrappedBuffer(serializedMessage)).addListener((ChannelFutureListener) cf -> {
                if (cf.isSuccess()) {
                    message.setStatus(Message.MessageStatus.SENT);
                    notifyMessageSent(message);
                    
                    // 设置超时处理
                    workerGroup.schedule(() -> {
                        CompletableFuture<Message> timeoutFuture = requestMap.remove(requestId);
                        if (timeoutFuture != null) {
                            logger.warn("DoIP message timeout: {}", requestId);
                            message.setStatus(Message.MessageStatus.TIMEOUT);
                            timeoutFuture.completeExceptionally(new RuntimeException("Message timeout"));
                        }
                    }, config.getSessionTimeout(), java.util.concurrent.TimeUnit.MILLISECONDS);
                } else {
                    requestMap.remove(requestId);
                    logger.error("Failed to send DoIP message", cf.cause());
                    future.completeExceptionally(cf.cause());
                }
            });
            
        } catch (Exception e) {
            logger.error("Error sending DoIP message", e);
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    @Override
    public void receiveMessage(Message message) {
        try {
            message.setDirection(Message.MessageDirection.INBOUND);
            message.setStatus(Message.MessageStatus.RECEIVED);
            
            // 处理接收到的消息
            logger.debug("Received DoIP message: {}, serviceId: {}, methodId: {}",
                    message.getMessageId(), message.getServiceId(), message.getMethodId());
            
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
            logger.error("Error processing received DoIP message", e);
            message.setStatus(Message.MessageStatus.ERROR);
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
        return String.format("DOIP-%d-%d-%d-%d",
                config.getServiceId(),
                config.getInstanceId(),
                config.getMethodId(),
                sequenceNumber.incrementAndGet());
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
    private class DoIpMessageHandler extends ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            ByteBuf buffer = (ByteBuf) msg;
            try {
                // 读取所有可用字节
                byte[] data = new byte[buffer.readableBytes()];
                buffer.readBytes(data);
                
                // 使用DoIP专用序列化器反序列化消息
                Message message = messageSerializer.deserialize(data);
                
                // 处理消息
                receiveMessage(message);
                
            } catch (Exception e) {
                logger.error("Error reading DoIP message", e);
                notifyError(e);
            } finally {
                buffer.release();
            }
        }
        
        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            logger.error("DoIP protocol error", cause);
            notifyError((Exception) cause);
            ctx.close();
        }
        
        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            logger.info("DoIP channel activated: {}", ctx.channel().remoteAddress());
        }
        
        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            logger.info("DoIP channel inactivated: {}", ctx.channel().remoteAddress());
            
            // 通知所有等待中的请求超时
            requestMap.forEach((key, future) -> {
                if (!future.isDone()) {
                    future.completeExceptionally(new RuntimeException("Connection closed"));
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