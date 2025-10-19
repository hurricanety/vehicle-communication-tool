package com.vehicle.communication.config;

import java.util.List;

/**
 * 配置文件解析器接口
 */
public interface ConfigParser<T> {
    /**
     * 从文件解析单个配置
     */
    T parse(String filePath);
    
    /**
     * 从文件解析配置列表
     */
    List<T> parseList(String filePath);
    
    /**
     * 将配置保存到文件
     */
    void save(T config, String filePath);
    
    /**
     * 将配置列表保存到文件
     */
    void saveList(List<T> configs, String filePath);
}