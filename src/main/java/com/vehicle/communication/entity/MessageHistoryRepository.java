package com.vehicle.communication.entity;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 消息历史记录仓库接口
 */
@Repository
public interface MessageHistoryRepository extends JpaRepository<MessageHistory, String> {

    /**
     * 根据协议类型查询消息历史
     */
    Page<MessageHistory> findByProtocolType(String protocolType, Pageable pageable);

    /**
     * 根据方向查询消息历史
     */
    Page<MessageHistory> findByDirection(String direction, Pageable pageable);

    /**
     * 根据状态查询消息历史
     */
    Page<MessageHistory> findByStatus(String status, Pageable pageable);

    /**
     * 根据时间范围查询消息历史
     */
    Page<MessageHistory> findByTimestampBetween(LocalDateTime startTime, LocalDateTime endTime, Pageable pageable);

    /**
     * 复合查询：根据协议类型、方向和时间范围
     */
    Page<MessageHistory> findByProtocolTypeAndDirectionAndTimestampBetween(
            String protocolType, String direction, 
            LocalDateTime startTime, LocalDateTime endTime, 
            Pageable pageable);

    /**
     * 查询最近的消息
     */
    List<MessageHistory> findTopNByOrderByTimestampDesc(int limit);

    /**
     * 删除指定时间之前的消息历史
     */
    void deleteByTimestampBefore(LocalDateTime timestamp);

    /**
     * 统计不同协议类型的消息数量
     */
    @Query("SELECT m.protocolType, COUNT(m) FROM MessageHistory m GROUP BY m.protocolType")
    List<Object[]> countByProtocolType();

    /**
     * 统计不同状态的消息数量
     */
    @Query("SELECT m.status, COUNT(m) FROM MessageHistory m GROUP BY m.status")
    List<Object[]> countByStatus();
}