package com.yupi.yuaicodemother.mcp.demo;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.yupi.yuaicodemother.ai.tools.FileWriteTool;
import com.yupi.yuaicodemother.ai.tools.FileReadTool;
import com.yupi.yuaicodemother.mcp.client.McpClient;
import com.yupi.yuaicodemother.mcp.model.ComparisonResult;
import com.yupi.yuaicodemother.mcp.model.DemoResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Tools vs MCP 对比演示服务
 */
@Service
@Slf4j
public class ToolsVsMcpDemoService {

    @Resource
    private FileWriteTool fileWriteTool;

    @Resource
    private FileReadTool fileReadTool;

    @Resource
    private McpClient mcpClient;

    /**
     * 演示 1：使用 Tools 写入文件
     */
    public DemoResult demoToolsWrite(String filePath, String content) {
        log.info("=== 演示 Tools 方式写入文件 ===");
        
        long startTime = System.currentTimeMillis();
        boolean success = false;
        String message = "";
        
        try {
            // 注意：FileWriteTool 需要 appId 参数，这里使用 0L 作为演示
            String result = fileWriteTool.writeFile(filePath, content, 0L);
            success = result.contains("成功");
            message = "✅ Tools: " + result;
            log.info(message);
        } catch (Exception e) {
            message = "❌ Tools: 文件写入失败 - " + e.getMessage();
            log.error(message, e);
        }
        
        long duration = System.currentTimeMillis() - startTime;
        
        return DemoResult.builder()
                .method("Tools")
                .operation("write")
                .filePath(filePath)
                .duration(duration)
                .success(success)
                .message(message)
                .build();
    }

    /**
     * 演示 2：使用 MCP 写入文件
     */
    public DemoResult demoMcpWrite(String filePath, String content) {
        log.info("=== 演示 MCP 方式写入文件 ===");
        
        long startTime = System.currentTimeMillis();
        boolean success = false;
        String message = "";
        
        try {
            if (!mcpClient.isRunning()) {
                throw new IllegalStateException("MCP Server 未运行");
            }
            
            String response = mcpClient.callTool("mcp_write_file", Map.of(
                    "filePath", filePath,
                    "content", content
            ));
            
            // 解析响应
            JSONObject jsonResponse = JSONUtil.parseObj(response);
            if (jsonResponse.containsKey("result")) {
                success = true;
                message = "✅ MCP: 文件写入成功";
            } else if (jsonResponse.containsKey("error")) {
                message = "❌ MCP: " + jsonResponse.getJSONObject("error").getStr("message");
            }
            
            log.info(message);
        } catch (Exception e) {
            message = "❌ MCP: 文件写入失败 - " + e.getMessage();
            log.error(message, e);
        }
        
        long duration = System.currentTimeMillis() - startTime;
        
        return DemoResult.builder()
                .method("MCP")
                .operation("write")
                .filePath(filePath)
                .duration(duration)
                .success(success)
                .message(message)
                .build();
    }

    /**
     * 演示 3：使用 Tools 读取文件
     */
    public DemoResult demoToolsRead(String filePath) {
        log.info("=== 演示 Tools 方式读取文件 ===");
        
        long startTime = System.currentTimeMillis();
        boolean success = false;
        String message = "";
        String content = null;
        
        try {
            // 注意：FileReadTool 需要 appId 参数，这里使用 0L 作为演示
            content = fileReadTool.readFile(filePath, 0L);
            success = !content.contains("错误") && !content.contains("失败");
            message = success ? "✅ Tools: 文件读取成功" : "❌ Tools: " + content;
            log.info(message);
        } catch (Exception e) {
            message = "❌ Tools: 文件读取失败 - " + e.getMessage();
            log.error(message, e);
        }
        
        long duration = System.currentTimeMillis() - startTime;
        
        return DemoResult.builder()
                .method("Tools")
                .operation("read")
                .filePath(filePath)
                .duration(duration)
                .success(success)
                .message(message)
                .content(content)
                .build();
    }

    /**
     * 演示 4：使用 MCP 读取文件
     */
    public DemoResult demoMcpRead(String filePath) {
        log.info("=== 演示 MCP 方式读取文件 ===");
        
        long startTime = System.currentTimeMillis();
        boolean success = false;
        String message = "";
        String content = null;
        
        try {
            if (!mcpClient.isRunning()) {
                throw new IllegalStateException("MCP Server 未运行");
            }
            
            String response = mcpClient.callTool("mcp_read_file", Map.of(
                    "filePath", filePath
            ));
            
            // 解析响应
            JSONObject jsonResponse = JSONUtil.parseObj(response);
            if (jsonResponse.containsKey("result")) {
                success = true;
                message = "✅ MCP: 文件读取成功";
                // 提取内容（简化处理）
                content = jsonResponse.toString();
            } else if (jsonResponse.containsKey("error")) {
                message = "❌ MCP: " + jsonResponse.getJSONObject("error").getStr("message");
            }
            
            log.info(message);
        } catch (Exception e) {
            message = "❌ MCP: 文件读取失败 - " + e.getMessage();
            log.error(message, e);
        }
        
        long duration = System.currentTimeMillis() - startTime;
        
        return DemoResult.builder()
                .method("MCP")
                .operation("read")
                .filePath(filePath)
                .duration(duration)
                .success(success)
                .message(message)
                .content(content)
                .build();
    }

    /**
     * 并行对比：同时测试 Tools 和 MCP
     */
    public ComparisonResult compare(String basePath, String content) {
        log.info("\n=== 开始并行对比 ===");
        
        String toolsPath = basePath + "_tools.txt";
        String mcpPath = basePath + "_mcp.txt";
        
        // 执行 Tools 方式
        DemoResult toolsResult = demoToolsWrite(toolsPath, content);
        
        // 执行 MCP 方式
        DemoResult mcpResult = demoMcpWrite(mcpPath, content);
        
        // 计算性能比率
        double speedRatio = toolsResult.getDuration() > 0 
                ? (double) mcpResult.getDuration() / toolsResult.getDuration() 
                : 0;
        
        String conclusion = String.format(
                "MCP 比 Tools 慢 %.2f 倍（Tools: %dms, MCP: %dms）",
                speedRatio,
                toolsResult.getDuration(),
                mcpResult.getDuration()
        );
        
        log.info("对比结论: {}", conclusion);
        
        return ComparisonResult.builder()
                .toolsResult(toolsResult)
                .mcpResult(mcpResult)
                .speedRatio(speedRatio)
                .conclusion(conclusion)
                .build();
    }

    /**
     * 性能压测：批量操作对比
     */
    public ComparisonResult performanceTest(int iterations) {
        log.info("\n=== 开始性能压测（{}次操作）===", iterations);
        
        long toolsTotalTime = 0;
        long mcpTotalTime = 0;
        int toolsSuccess = 0;
        int mcpSuccess = 0;
        
        for (int i = 0; i < iterations; i++) {
            String content = "Test content " + i;
            
            // Tools 测试
            DemoResult toolsResult = demoToolsWrite("demo/tools_" + i + ".txt", content);
            toolsTotalTime += toolsResult.getDuration();
            if (toolsResult.isSuccess()) {
                toolsSuccess++;
            }
            
            // MCP 测试
            DemoResult mcpResult = demoMcpWrite("demo/mcp_" + i + ".txt", content);
            mcpTotalTime += mcpResult.getDuration();
            if (mcpResult.isSuccess()) {
                mcpSuccess++;
            }
        }
        
        double speedRatio = toolsTotalTime > 0 
                ? (double) mcpTotalTime / toolsTotalTime 
                : 0;
        
        String conclusion = String.format(
                "压测结果：\n" +
                "- Tools: %d次成功，总耗时 %dms，平均 %dms/次\n" +
                "- MCP: %d次成功，总耗时 %dms，平均 %dms/次\n" +
                "- MCP 比 Tools 慢 %.2f 倍",
                toolsSuccess, toolsTotalTime, toolsTotalTime / iterations,
                mcpSuccess, mcpTotalTime, mcpTotalTime / iterations,
                speedRatio
        );
        
        log.info("压测结论:\n{}", conclusion);
        
        return ComparisonResult.builder()
                .toolsResult(DemoResult.builder()
                        .method("Tools")
                        .operation("batch_write")
                        .duration(toolsTotalTime)
                        .success(toolsSuccess == iterations)
                        .message(String.format("%d/%d 成功", toolsSuccess, iterations))
                        .build())
                .mcpResult(DemoResult.builder()
                        .method("MCP")
                        .operation("batch_write")
                        .duration(mcpTotalTime)
                        .success(mcpSuccess == iterations)
                        .message(String.format("%d/%d 成功", mcpSuccess, iterations))
                        .build())
                .speedRatio(speedRatio)
                .conclusion(conclusion)
                .build();
    }
}
