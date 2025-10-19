package com.vehicle.communication.entity;

import com.vehicle.communication.message.Message;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 消息历史服务
 */
@Service
@Slf4j
public class MessageHistoryService {

    @Autowired
    private MessageHistoryRepository historyRepository;

    /**
     * 保存消息到历史记录
     */
    public void saveMessage(Message message) {
        try {
            MessageHistory history = MessageHistory.fromMessage(message);
            historyRepository.save(history);
            log.debug("Saved message to history: {}", message.getMessageId());
        } catch (Exception e) {
            log.error("Failed to save message to history", e);
        }
    }

    /**
     * 获取所有消息历史（分页）
     */
    public Page<MessageHistory> getAllMessages(int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "timestamp"));
        return historyRepository.findAll(pageable);
    }

    /**
     * 根据协议类型查询消息历史
     */
    public Page<MessageHistory> getMessagesByProtocol(String protocolType, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "timestamp"));
        return historyRepository.findByProtocolType(protocolType, pageable);
    }

    /**
     * 根据消息ID查询
     */
    public Optional<MessageHistory> getMessageById(String messageId) {
        return historyRepository.findById(messageId);
    }

    /**
     * 根据时间范围查询消息历史
     */
    public Page<MessageHistory> getMessagesByTimeRange(LocalDateTime startTime, LocalDateTime endTime, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "timestamp"));
        return historyRepository.findByTimestampBetween(startTime, endTime, pageable);
    }

    /**
     * 获取最近的消息
     */
    public List<MessageHistory> getRecentMessages(int limit) {
        return historyRepository.findTopNByOrderByTimestampDesc(limit);
    }

    /**
     * 清理过期的消息历史
     */
    @Scheduled(cron = "0 0 1 * * ?") // 每天凌晨1点执行
    public void cleanupOldMessages() {
        try {
            // 删除30天前的消息历史
            LocalDateTime cutoffTime = LocalDateTime.now().minusDays(30);
            long deletedCount = historyRepository.countByTimestampBefore(cutoffTime);
            historyRepository.deleteByTimestampBefore(cutoffTime);
            log.info("Cleaned up {} old messages before {}", deletedCount, cutoffTime);
        } catch (Exception e) {
            log.error("Failed to cleanup old messages", e);
        }
    }

    /**
     * 获取消息统计信息
     */
    public MessageStatistics getMessageStatistics() {
        MessageStatistics statistics = new MessageStatistics();
        
        // 获取各协议类型的消息数量
        List<Object[]> protocolCounts = historyRepository.countByProtocolType();
        for (Object[] count : protocolCounts) {
            statistics.getProtocolCounts().put((String) count[0], (Long) count[1]);
        }
        
        // 获取各状态的消息数量
        List<Object[]> statusCounts = historyRepository.countByStatus();
        for (Object[] count : statusCounts) {
            statistics.getStatusCounts().put((String) count[0], (Long) count[1]);
        }
        
        // 获取总消息数
        statistics.setTotalCount(historyRepository.count());
        
        return statistics;
    }

    /**
     * 消息统计信息类
     */
    @Data
    public static class MessageStatistics {
        private long totalCount;
        private java.util.Map<String, Long> protocolCounts = new java.util.HashMap<>();
        private java.util.Map<String, Long> statusCounts = new java.util.HashMap<>();
    }
}