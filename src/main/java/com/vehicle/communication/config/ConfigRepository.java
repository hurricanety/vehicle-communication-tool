package com.vehicle.communication.config;

import com.vehicle.communication.entity.ConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 配置数据访问层
 */
@Repository
public interface ConfigRepository extends JpaRepository<ConfigEntity, Long> {
    
    /**
     * 根据名称查找配置
     */
    Optional<ConfigEntity> findByName(String name);
    
    /**
     * 根据协议类型查找配置
     */
    List<ConfigEntity> findByProtocolType(String protocolType);
    
    /**
     * 检查名称是否已存在
     */
    boolean existsByName(String name);
    
    /**
     * 根据名称删除配置
     */
    void deleteByName(String name);
}