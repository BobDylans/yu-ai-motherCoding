package com.yupi.yuaicodemother.ai.tools;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.yupi.yuaicodemother.mcp.client.McpClient;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * MCP 文件读取工具
 * 通过 MCP 协议调用外部 Node.js 服务读取文件
 */
@Slf4j
@Component
public class McpFileReadTool extends BaseTool {

    @Resource
    private McpClient mcpClient;

    @Tool("通过 MCP 协议读取文件内容（演示跨进程工具调用，使用官方 filesystem MCP Server）")
    public String mcpReadFile(
            @P("文件的相对路径，例如：demo.txt 或 subdir/test.txt") String filePath
    ) {
        try {
            if (!mcpClient.isRunning()) {
                log.warn("MCP Server 未运行，无法执行文件读取");
                return "错误：MCP Server 未运行，无法读取文件。请确保 MCP Server 已启动。";
            }

            log.info("\n" +
                    "=================================================\n" +
                    "🔥 [MCP 工具调用] 通过 MCP 协议读取文件\n" +
                    "🔥 工具名称: mcpReadFile (跨进程调用)\n" +
                    "🔥 文件路径: {}\n" +
                    "🔥 MCP Server: @modelcontextprotocol/server-filesystem\n" +
                    "=================================================\n", filePath);

            // 调用 MCP Server 的 mcp_read_file 工具
            String response = mcpClient.callTool("mcp_read_file", Map.of(
                    "filePath", filePath
            ));

            JSONObject jsonResponse = JSONUtil.parseObj(response);
            
            if (jsonResponse.containsKey("result")) {
                JSONObject result = jsonResponse.getJSONObject("result");
                // 官方 MCP 返回格式：{"content": "文件内容..."}
                if (result.containsKey("content")) {
                    String content = result.getStr("content");
                    log.info("✅ [MCP 工具执行成功] 读取文件: {}", filePath);
                    return "✅ 文件内容：\n" + content;
                }
                return "MCP 文件读取完成";
            } else if (jsonResponse.containsKey("error")) {
                String errorMsg = jsonResponse.getJSONObject("error").getStr("message");
                log.error("MCP 工具执行失败: {}", errorMsg);
                return "错误：" + errorMsg;
            }

            return "MCP 文件读取完成";
        } catch (Exception e) {
            String errorMessage = "MCP 文件读取失败: " + e.getMessage();
            log.error(errorMessage, e);
            return errorMessage;
        }
    }

    @Override
    public String getToolName() {
        return "mcpReadFile";
    }

    @Override
    public String getDisplayName() {
        return "MCP 读取文件";
    }

    @Override
    public String generateToolExecutedResult(JSONObject arguments) {
        String filePath = arguments.getStr("filePath");
        return String.format("""
                [MCP 工具调用] %s
                文件路径: %s
                """, getDisplayName(), filePath);
    }
}
