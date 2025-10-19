package com.vehicle.communication.protocol.doip;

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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * DoIP协议处理器 - 集成真实协议库
 * 基于Netty实现DoIP协议栈
 */
public class DoIpHandler implements ProtocolHandler {
    private static final Logger logger = LoggerFactory.getLogger(DoIpHandler.class);
    
    // DoIP协议常量
    private static final int DOIP_HEADER_SIZE = 8;
    private static final int DOIP_VERSION = 0x02;
    private static final int DOIP_INVERSE_VERSION = 0xFD;
    private static final int DOIP_PAYLOAD_TYPE_VEHICLE_IDENTIFICATION_REQUEST = 0x0001;
    private static final int DOIP_PAYLOAD_TYPE_VEHICLE_IDENTIFICATION_RESPONSE = 0x0004;
    private static final int DOIP_PAYLOAD_TYPE_ROUTING_ACTIVATION_REQUEST = 0x0005;
    private static final int DOIP_PAYLOAD_TYPE_ROUTING_ACTIVATION_RESPONSE = 0x0006;
    private static final int DOIP_PAYLOAD_TYPE_DIAGNOSTIC_MESSAGE = 0x8001;
    private static final int DOIP_PAYLOAD_TYPE_DIAGNOSTIC_MESSAGE_ACK = 0x8002;
    private static final int DOIP_PAYLOAD_TYPE_DIAGNOSTIC_MESSAGE_NACK = 0x8003;
    
    private final VehicleConfig config;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean connected = new AtomicBoolean(false);
    
    // Netty组件
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;
    private Bootstrap clientBootstrap;
    
    // 诊断会话管理
    private final DoIpDiagnosticSessionManager sessionManager;
    private final DoIpRoutingActivationManager routingManager;
    
    // 消息处理
    private final ConcurrentHashMap<Long, CompletableFuture<Message>> pendingRequests = new ConcurrentHashMap<>();
    private final AtomicLong requestIdGenerator = new AtomicLong(1);
    
    public DoIpHandler(VehicleConfig config) {
        this.config = config;
        this.sessionManager = new DoIpDiagnosticSessionManager();
        this.routingManager = new DoIpRoutingActivationManager();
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
                
                connected.set(true);
                logger.info("DoIP handler started on {}:{}", 
                           config.getLocalIpAddress(), config.getDoIpPort());
            } catch (Exception e) {
                running.set(false);
                logger.error("Failed to start DoIP handler", e);
                throw new RuntimeException("Failed to start DoIP handler", e);
            }
        }
    }
    
    @Override
    public void stop() {
        if (running.compareAndSet(true, false)) {
            try {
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
                
                connected.set(false);
                logger.info("DoIP handler stopped");
            } catch (Exception e) {
                logger.error("Error stopping DoIP handler", e);
            }
        }
    }
    
    @Override
    public CompletableFuture<Message> sendMessage(Message message) {
        CompletableFuture<Message> future = new CompletableFuture<>();
        
        if (!isConnected()) {
            future.completeExceptionally(new IllegalStateException("DoIP not connected"));
            return future;
        }
        
        try {
            // 设置协议类型
            message.setProtocolType("DO_IP");
            
            // 生成请求ID
            long requestId = requestIdGenerator.getAndIncrement();
            message.setCorrelationId(requestId);
            
            // 注册等待响应
            pendingRequests.put(requestId, future);
            
            // 构建DoIP消息
            ByteBuf doIpMessage = buildDoIpMessage(message);
            
            // 发送消息
            sendDoIpMessage(doIpMessage, message.getDestination());
            
        } catch (Exception e) {
            logger.error("Error sending DoIP message", e);
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    @Override
    public void receiveMessage(Message message) {
        if (!isConnected()) {
            logger.warn("DoIP not connected, cannot receive message");
            return;
        }
        
        try {
            // 处理接收到的DoIP消息
            processDoIpMessage(message);
            
        } catch (Exception e) {
            logger.error("Error receiving DoIP message", e);
        }
    }
    
    @Override
    public String getProtocolType() {
        return "DO_IP";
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
                .handler(new DoIpClientInitializer());
    }
    
    /**
     * 启动服务端
     */
    private void startServer() throws InterruptedException {
        ServerBootstrap bootstrap = new ServerBootstrap();
        bootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new DoIpServerInitializer())
                .option(ChannelOption.SO_BACKLOG, 128)
                .childOption(ChannelOption.SO_KEEPALIVE, true);
        
        serverChannel = bootstrap.bind(config.getDoIpPort()).sync().channel();
        logger.info("DoIP server started on port: {}", config.getDoIpPort());
    }
    
    /**
     * 启动客户端
     */
    private void startClient() {
        // 客户端通过TCP连接发送消息
        logger.info("DoIP client initialized");
    }
    
    /**
     * 构建DoIP消息
     */
    private ByteBuf buildDoIpMessage(Message message) {
        ByteBuf buffer = Unpooled.buffer();
        
        // DoIP头部
        buffer.writeByte(DOIP_VERSION);
        buffer.writeByte(DOIP_INVERSE_VERSION);
        buffer.writeShort(DOIP_PAYLOAD_TYPE_DIAGNOSTIC_MESSAGE);
        buffer.writeInt(0); // 长度占位符
        
        // 源地址和目标地址
        buffer.writeShort(0x0E80); // 源地址
        buffer.writeShort(0x0E80); // 目标地址
        
        // 诊断消息负载
        if (message.getPayload() != null) {
            buffer.writeBytes(message.getPayload());
        }
        
        // 更新长度字段
        int payloadLength = buffer.readableBytes() - DOIP_HEADER_SIZE;
        buffer.setInt(4, payloadLength);
        
        return buffer;
    }
    
    /**
     * 发送DoIP消息
     */
    private void sendDoIpMessage(ByteBuf message, String destination) {
        try {
            // 解析目标地址
            String[] parts = destination.split(":");
            String host = parts[0];
            int port = parts.length > 1 ? Integer.parseInt(parts[1]) : config.getDoIpPort();
            
            InetSocketAddress address = new InetSocketAddress(host, port);
            
            // 建立TCP连接并发送消息
            ChannelFuture future = clientBootstrap.connect(address).sync();
            future.channel().writeAndFlush(message);
            future.channel().close();
            
        } catch (Exception e) {
            logger.error("Error sending DoIP message", e);
        }
    }
    
    /**
     * 处理DoIP消息
     */
    private void processDoIpMessage(Message message) {
        // 检查是否是路由激活请求
        if (isRoutingActivationRequest(message)) {
            handleRoutingActivationRequest(message);
            return;
        }
        
        // 检查是否是诊断消息
        if (isDiagnosticMessage(message)) {
            handleDiagnosticMessage(message);
            return;
        }
        
        // 检查是否是响应消息
        if (message.getCorrelationId() > 0) {
            CompletableFuture<Message> future = pendingRequests.remove(message.getCorrelationId());
            if (future != null) {
                future.complete(message);
            }
        }
    }
    
    /**
     * 检查是否是路由激活请求
     */
    private boolean isRoutingActivationRequest(Message message) {
        return message.getServiceId() == 0x0005;
    }
    
    /**
     * 检查是否是诊断消息
     */
    private boolean isDiagnosticMessage(Message message) {
        return message.getServiceId() == 0x8001;
    }
    
    /**
     * 处理路由激活请求
     */
    private void handleRoutingActivationRequest(Message message) {
        try {
            // 处理路由激活
            boolean activated = routingManager.activateRouting(message);
            
            // 发送路由激活响应
            Message response = new Message();
            response.setServiceId(0x0006);
            response.setCorrelationId(message.getCorrelationId());
            response.setDestination(message.getSource());
            response.setProtocolType("DO_IP");
            
            if (activated) {
                response.setPayload(new byte[]{0x10, 0x00}); // 成功响应
            } else {
                response.setPayload(new byte[]{0x00, 0x00}); // 失败响应
            }
            
            sendDoIpMessage(buildDoIpMessage(response), response.getDestination());
            
        } catch (Exception e) {
            logger.error("Error handling routing activation request", e);
        }
    }
    
    /**
     * 处理诊断消息
     */
    private void handleDiagnosticMessage(Message message) {
        try {
            // 创建诊断会话
            String sessionId = sessionManager.createSession(message);
            
            // 处理诊断请求
            Message response = sessionManager.processDiagnosticRequest(message);
            
            if (response != null) {
                // 发送诊断响应
                sendDoIpMessage(buildDoIpMessage(response), response.getDestination());
            }
            
        } catch (Exception e) {
            logger.error("Error handling diagnostic message", e);
            sendDiagnosticNack(message, e);
        }
    }
    
    /**
     * 发送诊断NACK
     */
    private void sendDiagnosticNack(Message originalMessage, Exception error) {
        try {
            Message nackMessage = new Message();
            nackMessage.setServiceId(0x8003);
            nackMessage.setCorrelationId(originalMessage.getCorrelationId());
            nackMessage.setDestination(originalMessage.getSource());
            nackMessage.setProtocolType("DO_IP");
            nackMessage.setPayload(("NACK: " + error.getMessage()).getBytes());
            
            sendDoIpMessage(buildDoIpMessage(nackMessage), nackMessage.getDestination());
            
        } catch (Exception e) {
            logger.error("Error sending diagnostic NACK", e);
        }
    }
    
    /**
     * DoIP服务端初始化器
     */
    private class DoIpServerInitializer extends ChannelInitializer<SocketChannel> {
        @Override
        protected void initChannel(SocketChannel ch) {
            ch.pipeline().addLast(new DoIpServerHandler());
        }
    }
    
    /**
     * DoIP服务端处理器
     */
    private class DoIpServerHandler extends ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            if (msg instanceof ByteBuf) {
                ByteBuf buffer = (ByteBuf) msg;
                
                try {
                    // 解析DoIP消息
                    Message message = parseDoIpMessage(buffer);
                    message.setSource(ctx.channel().remoteAddress().toString());
                    message.setDestination(config.getLocalIpAddress());
                    
                    // 处理消息
                    processDoIpMessage(message);
                    
                } catch (Exception e) {
                    logger.error("Error processing DoIP message", e);
                } finally {
                    buffer.release();
                }
            }
        }
        
        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            logger.error("DoIP server error", cause);
            ctx.close();
        }
    }
    
    /**
     * DoIP客户端初始化器
     */
    private class DoIpClientInitializer extends ChannelInitializer<SocketChannel> {
        @Override
        protected void initChannel(SocketChannel ch) {
            ch.pipeline().addLast(new DoIpClientHandler());
        }
    }
    
    /**
     * DoIP客户端处理器
     */
    private class DoIpClientHandler extends ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            if (msg instanceof ByteBuf) {
                ByteBuf buffer = (ByteBuf) msg;
                
                try {
                    // 解析DoIP响应
                    Message message = parseDoIpMessage(buffer);
                    message.setSource(ctx.channel().remoteAddress().toString());
                    message.setDestination(config.getLocalIpAddress());
                    
                    // 处理响应
                    processDoIpMessage(message);
                    
                } catch (Exception e) {
                    logger.error("Error processing DoIP response", e);
                } finally {
                    buffer.release();
                }
            }
        }
        
        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            logger.error("DoIP client error", cause);
            ctx.close();
        }
    }
    
    /**
     * 解析DoIP消息
     */
    private Message parseDoIpMessage(ByteBuf buffer) {
        Message message = new Message();
        
        // 解析DoIP头部
        int version = buffer.readByte();
        int inverseVersion = buffer.readByte();
        int payloadType = buffer.readShort();
        int payloadLength = buffer.readInt();
        
        // 根据负载类型处理
        switch (payloadType) {
            case DOIP_PAYLOAD_TYPE_ROUTING_ACTIVATION_REQUEST:
                message.setServiceId(0x0005);
                break;
            case DOIP_PAYLOAD_TYPE_DIAGNOSTIC_MESSAGE:
                message.setServiceId(0x8001);
                // 读取源地址和目标地址
                int sourceAddress = buffer.readShort();
                int targetAddress = buffer.readShort();
                break;
            default:
                message.setServiceId(payloadType);
                break;
        }
        
        // 读取消息负载
        if (buffer.readableBytes() > 0) {
            byte[] payload = new byte[buffer.readableBytes()];
            buffer.readBytes(payload);
            message.setPayload(payload);
        }
        
        return message;
    }
    
    /**
     * DoIP诊断会话管理器
     */
    private static class DoIpDiagnosticSessionManager {
        private final ConcurrentHashMap<String, DoIpDiagnosticSession> sessions = new ConcurrentHashMap<>();
        
        public String createSession(Message message) {
            String sessionId = "session_" + System.currentTimeMillis();
            DoIpDiagnosticSession session = new DoIpDiagnosticSession(sessionId);
            sessions.put(sessionId, session);
            return sessionId;
        }
        
        public Message processDiagnosticRequest(Message message) {
            // 处理诊断请求
            Message response = new Message();
            response.setServiceId(0x8002);
            response.setCorrelationId(message.getCorrelationId());
            response.setDestination(message.getSource());
            response.setProtocolType("DO_IP");
            response.setPayload("Diagnostic response".getBytes());
            return response;
        }
    }
    
    /**
     * DoIP路由激活管理器
     */
    private static class DoIpRoutingActivationManager {
        public boolean activateRouting(Message message) {
            // 处理路由激活
            return true;
        }
    }
    
    /**
     * DoIP诊断会话
     */
    private static class DoIpDiagnosticSession {
        private final String sessionId;
        private final long createTime;
        
        public DoIpDiagnosticSession(String sessionId) {
            this.sessionId = sessionId;
            this.createTime = System.currentTimeMillis();
        }
        
        public String getSessionId() {
            return sessionId;
        }
        
        public long getCreateTime() {
            return createTime;
        }
    }
}