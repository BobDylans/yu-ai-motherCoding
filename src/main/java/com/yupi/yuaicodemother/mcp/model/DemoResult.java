package com.yupi.yuaicodemother.mcp.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 演示结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DemoResult {
    
    /**
     * 方法类型：Tools 或 MCP
     */
    private String method;
    
    /**
     * 操作类型：write、read、delete 等
     */
    private String operation;
    
    /**
     * 文件路径
     */
    private String filePath;
    
    /**
     * 执行耗时（毫秒）
     */
    private long duration;
    
    /**
     * 是否成功
     */
    private boolean success;
    
    /**
     * 消息
     */
    private String message;
    
    /**
     * 文件内容（读取操作时使用）
     */
    private String content;
}
