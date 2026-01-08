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
 * MCP 文件写入工具
 * 通过 MCP 协议调用外部 Node.js 服务进行文件操作
 */
@Slf4j
@Component
public class McpFileWriteTool extends BaseTool {

    @Resource
    private McpClient mcpClient;

    @Tool("通过 MCP 协议写入文件（演示跨进程工具调用，使用官方 filesystem MCP Server）")
    public String mcpWriteFile(
            @P("文件的相对路径，例如：demo.txt 或 subdir/test.txt") String filePath,
            @P("要写入的文件内容") String content
    ) {
        try {
            if (!mcpClient.isRunning()) {
                log.warn("MCP Server 未运行，无法执行文件写入");
                return "错误：MCP Server 未运行，无法写入文件。请确保 MCP Server 已启动。";
            }

            log.info("\n" +
                    "=================================================\n" +
                    "🔥 [MCP 工具调用] 通过 MCP 协议写入文件\n" +
                    "🔥 工具名称: mcpWriteFile (跨进程调用)\n" +
                    "🔥 文件路径: {}\n" +
                    "🔥 MCP Server: @modelcontextprotocol/server-filesystem\n" +
                    "=================================================\n", filePath);

            // 调用 MCP Server 的 mcp_write_file 工具
            String response = mcpClient.callTool("mcp_write_file", Map.of(
                    "filePath", filePath,
                    "content", content
            ));

            JSONObject jsonResponse = JSONUtil.parseObj(response);
            
            if (jsonResponse.containsKey("result")) {
                JSONObject result = jsonResponse.getJSONObject("result");
                // 官方 MCP 返回格式：{"content": "Successfully wrote to xxx"}
                if (result.containsKey("content")) {
                    String message = result.getStr("content");
                    log.info("✅ [MCP 工具执行成功] {}", message);
                    return "✅ " + message;
                }
                return "MCP 文件写入完成: " + filePath;
            } else if (jsonResponse.containsKey("error")) {
                String errorMsg = jsonResponse.getJSONObject("error").getStr("message");
                log.error("MCP 工具执行失败: {}", errorMsg);
                return "错误：" + errorMsg;
            }

            return "MCP 文件写入完成";
        } catch (Exception e) {
            String errorMessage = "MCP 文件写入失败: " + e.getMessage();
            log.error(errorMessage, e);
            return errorMessage;
        }
    }

    @Override
    public String getToolName() {
        return "mcpWriteFile";
    }

    @Override
    public String getDisplayName() {
        return "MCP 写入文件";
    }

    @Override
    public String generateToolExecutedResult(JSONObject arguments) {
        String filePath = arguments.getStr("filePath");
        String content = arguments.getStr("content");
        int contentLength = content != null ? content.length() : 0;
        return String.format("""
                [MCP 工具调用] %s
                文件路径: %s
                内容长度: %d 字符
                """, getDisplayName(), filePath, contentLength);
    }
}
