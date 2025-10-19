package com.vehicle.communication.message;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 消息队列接口
 */
public interface MessageQueue {
    
    /**
     * 入队消息
     */
    void enqueue(Message message) throws InterruptedException;
    
    /**
     * 出队消息
     */
    Message dequeue() throws InterruptedException;
    
    /**
     * 带超时的出队
     */
    Message dequeue(long timeout, TimeUnit unit) throws InterruptedException;
    
    /**
     * 获取队列大小
     */
    int size();
    
    /**
     * 清空队列
     */
    void clear();
    
    /**
     * 检查队列是否为空
     */
    boolean isEmpty();
    
    /**
     * 检查队列是否已满
     */
    boolean isFull();
}

/**
 * 消息队列实现
 */
class BlockingMessageQueue implements MessageQueue {
    private final BlockingQueue<Message> queue;
    
    public BlockingMessageQueue(BlockingQueue<Message> queue) {
        this.queue = queue;
    }
    
    @Override
    public void enqueue(Message message) throws InterruptedException {
        queue.put(message);
    }
    
    @Override
    public Message dequeue() throws InterruptedException {
        return queue.take();
    }
    
    @Override
    public Message dequeue(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }
    
    @Override
    public int size() {
        return queue.size();
    }
    
    @Override
    public void clear() {
        queue.clear();
    }
    
    @Override
    public boolean isEmpty() {
        return queue.isEmpty();
    }
    
    @Override
    public boolean isFull() {
        if (queue instanceof java.util.concurrent.ArrayBlockingQueue) {
            return queue.remainingCapacity() == 0;
        }
        return false;
    }
}