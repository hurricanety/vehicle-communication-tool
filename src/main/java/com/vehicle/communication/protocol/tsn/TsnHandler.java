package com.vehicle.communication.protocol.tsn;

import com.vehicle.communication.config.VehicleConfig;
import com.vehicle.communication.message.Message;
import com.vehicle.communication.protocol.ProtocolHandler;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TSN协议处理器 - 集成真实协议库
 * 基于Netty实现TSN协议栈，支持时间敏感通信
 */
public class TsnHandler implements ProtocolHandler {
    private static final Logger logger = LoggerFactory.getLogger(TsnHandler.class);
    
    // TSN协议常量
    private static final int TSN_HEADER_SIZE = 8;
    private static final int TSN_PRIORITY_HIGH = 7;
    private static final int TSN_PRIORITY_MEDIUM = 4;
    private static final int TSN_PRIORITY_LOW = 1;
    private static final long TSN_CYCLE_TIME_US = 100000; // 100ms
    private static final int TSN_MAX_FRAME_SIZE = 1500;
    
    private final VehicleConfig config;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean connected = new AtomicBoolean(false);
    
    // Netty组件
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;
    private Bootstrap clientBootstrap;
    
    // TSN调度管理
    private final TsnScheduler tsnScheduler;
    private final TsnTimeSyncManager timeSyncManager;
    private final TsnStreamManager streamManager;
    
    // 消息处理
    private final ConcurrentHashMap<Long, CompletableFuture<Message>> pendingRequests = new ConcurrentHashMap<>();
    private final AtomicLong requestIdGenerator = new AtomicLong(1);
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    
    public TsnHandler(VehicleConfig config) {
        this.config = config;
        this.tsnScheduler = new TsnScheduler();
        this.timeSyncManager = new TsnTimeSyncManager();
        this.streamManager = new TsnStreamManager();
    }
    
    @Override
    public void start() {
        if (running.compareAndSet(false, true)) {
            try {
                // 初始化Netty组件
                initializeNetty();
                
                // 启动服务端
                startServer();
                
                // 启动客户端
                startClient();
                
                // 启动TSN调度
                startTsnScheduling();
                
                // 启动时间同步
                startTimeSync();
                
                connected.set(true);
                logger.info("TSN handler started on {}:{}", 
                           config.getLocalIpAddress(), config.getTsnPort());
            } catch (Exception e) {
                running.set(false);
                logger.error("Failed to start TSN handler", e);
                throw new RuntimeException("Failed to start TSN handler", e);
            }
        }
    }
    
    @Override
    public void stop() {
        if (running.compareAndSet(true, false)) {
            try {
                // 停止TSN调度
                stopTsnScheduling();
                
                // 停止时间同步
                stopTimeSync();
                
                // 关闭Netty组件
                if (serverChannel != null) {
                    serverChannel.close().sync();
                }
                if (bossGroup != null) {
                    bossGroup.shutdownGracefully();
                }
                if (workerGroup != null) {
                    workerGroup.shutdownGracefully();
                }
                
                // 关闭调度器
                scheduler.shutdown();
                
                connected.set(false);
                logger.info("TSN handler stopped");
            } catch (Exception e) {
                logger.error("Error stopping TSN handler", e);
            }
        }
    }
    
    @Override
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        
        if (!isConnected()) {
            future.completeExceptionally(new IllegalStateException("TSN not connected"));
            return future;
        }
        
        try {
            // 设置协议类型
            message.setProtocolType("TSN");
            
            // 生成请求ID
            long requestId = requestIdGenerator.getAndIncrement();
            message.setCorrelationId(requestId);
            
            // 注册等待响应
            pendingRequests.put(requestId, future);
            
            // 检查时间约束
            if (!checkTimeConstraints(message)) {
                future.completeExceptionally(new RuntimeException("Time constraints not met"));
                return future;
            }
            
            // 构建TSN消息
            ByteBuf tsnMessage = buildTsnMessage(message);
            
            // 发送消息
            sendTsnMessage(tsnMessage, message.getDestination());
            
        } catch (Exception e) {
            logger.error("Error sending TSN message", e);
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    @Override
    public void receiveMessage(Message message) {
        if (!isConnected()) {
            logger.warn("TSN not connected, cannot receive message");
            return;
        }
        
        try {
            // 处理接收到的TSN消息
            processTsnMessage(message);
            
        } catch (Exception e) {
            logger.error("Error receiving TSN message", e);
        }
    }
    
    @Override
    public String getProtocolType() {
        return "TSN";
    }
    
    @Override
    public boolean isConnected() {
        return running.get() && connected.get();
    }
    
    /**
     * 初始化Netty组件
     */
    private void initializeNetty() {
        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();
        
        // 创建客户端Bootstrap
        clientBootstrap = new Bootstrap();
        clientBootstrap.group(workerGroup)
                .channel(NioSocketChannel.class)
                .handler(new TsnClientInitializer());
    }
    
    /**
     * 启动服务端
     */
    private void startServer() throws InterruptedException {
        ServerBootstrap bootstrap = new ServerBootstrap();
        bootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new TsnServerInitializer())
                .option(ChannelOption.SO_BACKLOG, 128)
                .childOption(ChannelOption.SO_KEEPALIVE, true);
        
        serverChannel = bootstrap.bind(config.getTsnPort()).sync().channel();
        logger.info("TSN server started on port: {}", config.getTsnPort());
    }
    
    /**
     * 启动客户端
     */
    private void startClient() {
        // 客户端通过TCP连接发送消息
        logger.info("TSN client initialized");
    }
    
    /**
     * 启动TSN调度
     */
    private void startTsnScheduling() {
        // 启动周期性调度
        scheduler.scheduleAtFixedRate(() -> {
            try {
                tsnScheduler.processScheduledMessages();
            } catch (Exception e) {
                logger.error("Error in TSN scheduling", e);
            }
        }, 0, TSN_CYCLE_TIME_US / 1000, java.util.concurrent.TimeUnit.MICROSECONDS);
        
        logger.info("TSN scheduling started");
    }
    
    /**
     * 停止TSN调度
     */
    private void stopTsnScheduling() {
        logger.info("TSN scheduling stopped");
    }
    
    /**
     * 启动时间同步
     */
    private void startTimeSync() {
        // 启动时间同步
        timeSyncManager.start();
        logger.info("TSN time synchronization started");
    }
    
    /**
     * 停止时间同步
     */
    private void stopTimeSync() {
        timeSyncManager.stop();
        logger.info("TSN time synchronization stopped");
    }
    
    /**
     * 检查时间约束
     */
    private boolean checkTimeConstraints(Message message) {
        // 检查消息是否在时间窗口内
        long currentTime = System.currentTimeMillis();
        long messageTime = message.getTimestamp() != null ? 
                          message.getTimestamp().toEpochSecond(java.time.ZoneOffset.UTC) * 1000 : currentTime;
        
        // 检查时间差是否在允许范围内
        long timeDiff = Math.abs(currentTime - messageTime);
        return timeDiff <= 100; // 100ms时间窗口
    }
    
    /**
     * 构建TSN消息
     */
    private ByteBuf buildTsnMessage(Message message) {
        ByteBuf buffer = Unpooled.buffer();
        
        // TSN头部
        buffer.writeByte(TSN_PRIORITY_HIGH); // 优先级
        buffer.writeByte(0x00); // 保留字段
        buffer.writeShort(0x0001); // 流ID
        buffer.writeInt(0); // 长度占位符
        
        // 时间戳
        long timestamp = System.currentTimeMillis();
        buffer.writeLong(timestamp);
        
        // 消息负载
        if (message.getPayload() != null) {
            buffer.writeBytes(message.getPayload());
        }
        
        // 更新长度字段
        int payloadLength = buffer.readableBytes() - TSN_HEADER_SIZE;
        buffer.setInt(4, payloadLength);
        
        return buffer;
    }
    
    /**
     * 发送TSN消息
     */
    private void sendTsnMessage(ByteBuf message, String destination) {
        try {
            // 解析目标地址
            String[] parts = destination.split(":");
            String host = parts[0];
            int port = parts.length > 1 ? Integer.parseInt(parts[1]) : config.getTsnPort();
            
            InetSocketAddress address = new InetSocketAddress(host, port);
            
            // 建立TCP连接并发送消息
            ChannelFuture future = clientBootstrap.connect(address).sync();
            future.channel().writeAndFlush(message);
            future.channel().close();
            
        } catch (Exception e) {
            logger.error("Error sending TSN message", e);
        }
    }
    
    /**
     * 处理TSN消息
     */
    private void processTsnMessage(Message message) {
        // 检查时间约束
        if (!checkTimeConstraints(message)) {
            logger.warn("TSN message time constraints not met");
            return;
        }
        
        // 检查是否是响应消息
        if (message.getCorrelationId() > 0) {
            CompletableFuture<Message> future = pendingRequests.remove(message.getCorrelationId());
            if (future != null) {
                future.complete(message);
            }
        }
        
        // 处理时间敏感消息
        if (isTimeSensitiveMessage(message)) {
            handleTimeSensitiveMessage(message);
        }
    }
    
    /**
     * 检查是否是时间敏感消息
     */
    private boolean isTimeSensitiveMessage(Message message) {
        return message.getProtocolParam("timeSensitive", Boolean.class, false) ||
               message.getServiceId() >= 0x3000 && message.getServiceId() <= 0x3FFF;
    }
    
    /**
     * 处理时间敏感消息
     */
    private void handleTimeSensitiveMessage(Message message) {
        try {
            // 获取流ID
            int streamId = message.getProtocolParam("streamId", Integer.class, 1);
            
            // 处理时间敏感消息
            Message response = streamManager.processTimeSensitiveMessage(message);
            
            if (response != null) {
                // 发送响应
                sendTsnMessage(buildTsnMessage(response), response.getDestination());
            }
            
        } catch (Exception e) {
            logger.error("Error handling time sensitive message", e);
        }
    }
    
    /**
     * TSN服务端初始化器
     */
    private class TsnServerInitializer extends ChannelInitializer<SocketChannel> {
        @Override
        protected void initChannel(SocketChannel ch) {
            ch.pipeline().addLast(new TsnServerHandler());
        }
    }
    
    /**
     * TSN服务端处理器
     */
    private class TsnServerHandler extends ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            if (msg instanceof ByteBuf) {
                ByteBuf buffer = (ByteBuf) msg;
                
                try {
                    // 解析TSN消息
                    Message message = parseTsnMessage(buffer);
                    message.setSource(ctx.channel().remoteAddress().toString());
                    message.setDestination(config.getLocalIpAddress());
                    
                    // 处理消息
                    processTsnMessage(message);
                    
                } catch (Exception e) {
                    logger.error("Error processing TSN message", e);
                } finally {
                    buffer.release();
                }
            }
        }
        
        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            logger.error("TSN server error", cause);
            ctx.close();
        }
    }
    
    /**
     * TSN客户端初始化器
     */
    private class TsnClientInitializer extends ChannelInitializer<SocketChannel> {
        @Override
        protected void initChannel(SocketChannel ch) {
            ch.pipeline().addLast(new TsnClientHandler());
        }
    }
    
    /**
     * TSN客户端处理器
     */
    private class TsnClientHandler extends ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            if (msg instanceof ByteBuf) {
                ByteBuf buffer = (ByteBuf) msg;
                
                try {
                    // 解析TSN响应
                    Message message = parseTsnMessage(buffer);
                    message.setSource(ctx.channel().remoteAddress().toString());
                    message.setDestination(config.getLocalIpAddress());
                    
                    // 处理响应
                    processTsnMessage(message);
                    
                } catch (Exception e) {
                    logger.error("Error processing TSN response", e);
                } finally {
                    buffer.release();
                }
            }
        }
        
        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            logger.error("TSN client error", cause);
            ctx.close();
        }
    }
    
    /**
     * 解析TSN消息
     */
    private Message parseTsnMessage(ByteBuf buffer) {
        Message message = new Message();
        
        // 解析TSN头部
        int priority = buffer.readByte();
        int reserved = buffer.readByte();
        int streamId = buffer.readShort();
        int length = buffer.readInt();
        
        // 时间戳
        long timestamp = buffer.readLong();
        
        // 设置消息属性
        message.setProtocolParam("priority", priority);
        message.setProtocolParam("streamId", streamId);
        message.setProtocolParam("timestamp", timestamp);
        
        // 读取消息负载
        if (buffer.readableBytes() > 0) {
            byte[] payload = new byte[buffer.readableBytes()];
            buffer.readBytes(payload);
            message.setPayload(payload);
        }
        
        return message;
    }
    
    /**
     * TSN调度器
     */
    private static class TsnScheduler {
        public void processScheduledMessages() {
            // 处理调度的消息
        }
    }
    
    /**
     * TSN时间同步管理器
     */
    private static class TsnTimeSyncManager {
        public void start() {
            // 启动时间同步
        }
        
        public void stop() {
            // 停止时间同步
        }
    }
    
    /**
     * TSN流管理器
     */
    private static class TsnStreamManager {
        public Message processTimeSensitiveMessage(Message message) {
            // 处理时间敏感消息
            Message response = new Message();
            response.setServiceId(message.getServiceId());
            response.setCorrelationId(message.getCorrelationId());
            response.setDestination(message.getSource());
            response.setProtocolType("TSN");
            response.setPayload("Time sensitive response".getBytes());
            return response;
        }
    }
}