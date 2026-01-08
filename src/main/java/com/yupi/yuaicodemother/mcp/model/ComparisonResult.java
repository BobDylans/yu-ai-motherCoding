package com.yupi.yuaicodemother.mcp.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 对比结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComparisonResult {
    
    /**
     * Tools 方式的结果
     */
    private DemoResult toolsResult;
    
    /**
     * MCP 方式的结果
     */
    private DemoResult mcpResult;
    
    /**
     * 性能比率（MCP 耗时 / Tools 耗时）
     */
    private double speedRatio;
    
    /**
     * 对比结论
     */
    private String conclusion;
}
