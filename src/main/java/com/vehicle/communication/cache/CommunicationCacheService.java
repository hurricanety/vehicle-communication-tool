package com.vehicle.communication.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 通信缓存服务
 * 提供高性能的缓存机制，用于优化消息路由和协议转换
 */
@Service
@Slf4j
public class CommunicationCacheService {

    // 路由规则缓存 - 缓存消息到目标协议的映射
    private final LoadingCache<String, String> routingCache;
    
    // 协议转换缓存 - 缓存转换后的消息
    private final LoadingCache<String, byte[]> conversionCache;
    
    // 服务注册信息缓存
    private final LoadingCache<String, Map<String, Object>> serviceInfoCache;
    
    // 连接状态缓存
    private final LoadingCache<String, Boolean> connectionStatusCache;
    
    // 消息状态缓存
    private final LoadingCache<String, String> messageStatusCache;

    public CommunicationCacheService() {
        // 初始化各种缓存，设置合理的过期时间
        this.routingCache = new LoadingCache<>("routingCache", 5, TimeUnit.MINUTES, 1000);
        this.conversionCache = new LoadingCache<>("conversionCache", 2, TimeUnit.MINUTES, 5000);
        this.serviceInfoCache = new LoadingCache<>("serviceInfoCache", 10, TimeUnit.MINUTES, 500);
        this.connectionStatusCache = new LoadingCache<>("connectionStatusCache", 30, TimeUnit.SECONDS, 100);
        this.messageStatusCache = new LoadingCache<>("messageStatusCache", 30, TimeUnit.MINUTES, 10000);
        
        log.info("Communication cache service initialized with {} caches", 5);
    }

    // ===== 路由缓存相关方法 =====
    public String getCachedRoute(String cacheKey, Supplier<String> loader) {
        return routingCache.get(cacheKey, loader);
    }

    public void invalidateRouteCache(String cacheKey) {
        routingCache.invalidate(cacheKey);
    }

    public void clearRouteCache() {
        routingCache.clear();
    }

    // ===== 协议转换缓存相关方法 =====
    public byte[] getCachedConversion(String cacheKey, Supplier<byte[]> loader) {
        return conversionCache.get(cacheKey, loader);
    }

    public void invalidateConversionCache(String cacheKey) {
        conversionCache.invalidate(cacheKey);
    }

    public void clearConversionCache() {
        conversionCache.clear();
    }

    // ===== 服务信息缓存相关方法 =====
    public Map<String, Object> getCachedServiceInfo(String cacheKey, Supplier<Map<String, Object>> loader) {
        return serviceInfoCache.get(cacheKey, loader);
    }

    public void invalidateServiceInfoCache(String cacheKey) {
        serviceInfoCache.invalidate(cacheKey);
    }

    // ===== 连接状态缓存相关方法 =====
    public Boolean getCachedConnectionStatus(String cacheKey, Supplier<Boolean> loader) {
        return connectionStatusCache.get(cacheKey, loader);
    }

    public void invalidateConnectionStatusCache(String cacheKey) {
        connectionStatusCache.invalidate(cacheKey);
    }

    public void clearConnectionStatusCache() {
        connectionStatusCache.clear();
    }

    // ===== 消息状态缓存相关方法 =====
    public String getCachedMessageStatus(String messageId, Supplier<String> loader) {
        return messageStatusCache.get(messageId, loader);
    }

    public void updateMessageStatus(String messageId, String status) {
        messageStatusCache.put(messageId, status);
    }

    public void invalidateMessageStatus(String messageId) {
        messageStatusCache.invalidate(messageId);
    }

    // ===== 缓存统计信息 =====
    public Map<String, Object> getCacheStatistics() {
        Map<String, Object> stats = new ConcurrentHashMap<>();
        stats.put("routingCache", routingCache.getStats());
        stats.put("conversionCache", conversionCache.getStats());
        stats.put("serviceInfoCache", serviceInfoCache.getStats());
        stats.put("connectionStatusCache", connectionStatusCache.getStats());
        stats.put("messageStatusCache", messageStatusCache.getStats());
        return stats;
    }

    /**
     * 内部缓存实现类，支持自动加载和过期
     */
    private static class LoadingCache<K, V> {
        private final Map<K, CacheEntry<V>> cache = new ConcurrentHashMap<>();
        private final String name;
        private final long expiryTime;
        private final TimeUnit timeUnit;
        private final int maxSize;
        private final long expiryMillis;
        
        // 缓存统计
        private final long hits = 0;
        private final long misses = 0;
        private final long evictions = 0;

        public LoadingCache(String name, long expiryTime, TimeUnit timeUnit, int maxSize) {
            this.name = name;
            this.expiryTime = expiryTime;
            this.timeUnit = timeUnit;
            this.maxSize = maxSize;
            this.expiryMillis = timeUnit.toMillis(expiryTime);
        }

        public synchronized V get(K key, Supplier<V> loader) {
            CacheEntry<V> entry = cache.get(key);
            
            if (entry != null && !entry.isExpired()) {
                hits++;
                return entry.getValue();
            }
            
            // 缓存未命中或已过期
            misses++;
            
            // 加载新值
            V value = loader.get();
            
            // 检查缓存大小
            if (cache.size() >= maxSize) {
                evictOldest();
            }
            
            // 放入缓存
            cache.put(key, new CacheEntry<>(value, System.currentTimeMillis() + expiryMillis));
            return value;
        }

        public synchronized void put(K key, V value) {
            // 检查缓存大小
            if (cache.size() >= maxSize && !cache.containsKey(key)) {
                evictOldest();
            }
            
            cache.put(key, new CacheEntry<>(value, System.currentTimeMillis() + expiryMillis));
        }

        public synchronized void invalidate(K key) {
            cache.remove(key);
        }

        public synchronized void clear() {
            cache.clear();
        }

        private void evictOldest() {
            // 简单实现：移除第一个遇到的过期条目
            long oldestTime = Long.MAX_VALUE;
            K oldestKey = null;
            
            for (Map.Entry<K, CacheEntry<V>> entry : cache.entrySet()) {
                if (entry.getValue().getExpiryTime() < oldestTime) {
                    oldestTime = entry.getValue().getExpiryTime();
                    oldestKey = entry.getKey();
                }
            }
            
            if (oldestKey != null) {
                cache.remove(oldestKey);
                evictions++;
            }
        }

        public Map<String, Object> getStats() {
            Map<String, Object> stats = new ConcurrentHashMap<>();
            stats.put("name", name);
            stats.put("size", cache.size());
            stats.put("hits", hits);
            stats.put("misses", misses);
            stats.put("evictions", evictions);
            stats.put("expiryTime", expiryTime + " " + timeUnit.name());
            stats.put("maxSize", maxSize);
            return stats;
        }

        private static class CacheEntry<V> {
            private final V value;
            private final long expiryTime;

            public CacheEntry(V value, long expiryTime) {
                this.value = value;
                this.expiryTime = expiryTime;
            }

            public V getValue() {
                return value;
            }

            public long getExpiryTime() {
                return expiryTime;
            }

            public boolean isExpired() {
                return System.currentTimeMillis() > expiryTime;
            }
        }
    }
}