package com.vehicle.communication.protocol;

import com.vehicle.communication.config.SomeIpConfig;
import com.vehicle.communication.message.Message;
import com.vehicle.communication.message.serialization.SomeIpMessageSerializer;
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

/**
 * SOME/IP协议处理器实现
 */
@Component
public class SomeIpProtocolHandler implements ProtocolHandler {
    private static final Logger logger = LoggerFactory.getLogger(SomeIpProtocolHandler.class);
    private SomeIpConfig config;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;
    private Channel clientChannel;
    private final List<MessageListener> listeners = new ArrayList<>();
    private final ConcurrentMap<String, CompletableFuture<Message>> requestMap = new ConcurrentHashMap<>();
    private boolean running = false;
    
    @Autowired
    private SomeIpMessageSerializer messageSerializer;

    @Override
    public void initialize(CommunicationConfig config) {
        if (!(config instanceof SomeIpConfig)) {
            throw new IllegalArgumentException("Config must be SomeIpConfig");
        }
        this.config = (SomeIpConfig) config;
    }

    @Override
    public synchronized void start() {
        if (running) {
            logger.warn("SOME/IP protocol handler is already running");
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
            logger.info("SOME/IP protocol handler started successfully");
        } catch (Exception e) {
            logger.error("Failed to start SOME/IP protocol handler", e);
            stop();
            throw new RuntimeException("Failed to start SOME/IP protocol handler", e);
        }
    }

    private void startServer() throws InterruptedException {
        ServerBootstrap bootstrap = new ServerBootstrap();
        bootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ch.pipeline().addLast(new SomeIpMessageHandler());
                    }
                })
                .option(ChannelOption.SO_BACKLOG, 128)
                .childOption(ChannelOption.SO_KEEPALIVE, true);

        serverChannel = bootstrap.bind(config.getPort()).sync().channel();
        logger.info("SOME/IP server started on port: {}", config.getPort());
    }

    private void startClient() throws InterruptedException {
        Bootstrap bootstrap = new Bootstrap();
        bootstrap.group(workerGroup)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .handler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ch.pipeline().addLast(new SomeIpMessageHandler());
                    }
                });

        ChannelFuture future = bootstrap.connect(config.getEcuIp(), config.getPort()).sync();
        clientChannel = future.channel();
        logger.info("SOME/IP client connected to: {}:{}", config.getEcuIp(), config.getPort());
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
            logger.info("SOME/IP protocol handler stopped");
        } catch (Exception e) {
            logger.error("Failed to stop SOME/IP protocol handler", e);
        }
    }

    @Override
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        String requestId = generateRequestId(message);
        requestMap.put(requestId, future);

        try {
            if (!isConnected()) {
                throw new IllegalStateException("Not connected to server");
            }

            // 构建SOME/IP消息体
            ByteBuf buffer = encodeMessage(message);
            clientChannel.writeAndFlush(buffer).addListener((ChannelFutureListener) channelFuture -> {
                if (!channelFuture.isSuccess()) {
                    future.completeExceptionally(channelFuture.cause());
                    requestMap.remove(requestId);
                }
            });

            // 设置超时处理
            if (config.getRequestTimeout() > 0) {
                Thread.sleep(config.getRequestTimeout());
                if (!future.isDone()) {
                    future.completeExceptionally(new java.util.concurrent.TimeoutException("Request timed out"));
                    requestMap.remove(requestId);
                }
            }

            return future;
        } catch (Exception e) {
            future.completeExceptionally(e);
            requestMap.remove(requestId);
            return future;
        }
    }

    @Override
    public void receiveMessage(Message message) {
        // 这个方法在Netty处理器中会被调用
        notifyMessageReceived(message);
    }

    @Override
    public void registerMessageListener(MessageListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    @Override
    public String getProtocolType() {
        return "SOME_IP";
    }

    @Override
    public boolean isConnected() {
        return running && clientChannel != null && clientChannel.isActive();
    }

    private String generateRequestId(Message message) {
        return String.format("%d-%d-%d-%d", 
                config.getServiceId(), 
                config.getInstanceId(), 
                config.getMethodId(), 
                System.currentTimeMillis());
    }

    private ByteBuf encodeMessage(Message message) {
        // 使用SOME/IP专用序列化器序列化消息
        // 直接生成包含SOME/IP头部的完整消息
        return messageSerializer.serialize(message, 
                                          (int) config.getServiceId(), 
                                          (int) config.getInstanceId(), 
                                          (int) config.getMethodId());
    }

    private Message decodeMessage(ByteBuf buffer) {
        // 使用SOME/IP专用序列化器反序列化消息
        Message message = messageSerializer.deserialize(buffer);
        
        if (message != null) {
            // 确保协议类型设置正确
            message.setProtocolType(getProtocolType());
            return message;
        }
        
        // 如果反序列化失败，创建基本消息对象
        Message fallbackMessage = new Message();
        fallbackMessage.setProtocolType(getProtocolType());
        logger.warn("Failed to deserialize SOME/IP message, using fallback message");
        return fallbackMessage;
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
    private class SomeIpMessageHandler extends ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            ByteBuf buffer = (ByteBuf) msg;
            try {
                Message message = decodeMessage(buffer);
                receiveMessage(message);

                // 查找对应的请求并完成future
                String requestId = generateRequestId(message);
                CompletableFuture<Message> future = requestMap.remove(requestId);
                if (future != null) {
                    future.complete(message);
                }
            } finally {
                buffer.release();
            }
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            logger.error("SOME/IP protocol error", cause);
            listeners.forEach(listener -> listener.onError((Exception) cause));
            ctx.close();
        }
    }
}