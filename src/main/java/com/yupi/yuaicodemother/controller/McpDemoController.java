package com.yupi.yuaicodemother.controller;

import com.yupi.yuaicodemother.mcp.client.McpClient;
import com.yupi.yuaicodemother.mcp.demo.ToolsVsMcpDemoService;
import com.yupi.yuaicodemother.mcp.model.ComparisonResult;
import com.yupi.yuaicodemother.mcp.model.DemoResult;
import jakarta.annotation.Resource;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * MCP 演示 Controller
 * 用于展示 Tools 和 MCP 的区别
 */
@RestController
@RequestMapping("/mcp-demo")
@Slf4j
public class McpDemoController {

    @Resource
    private ToolsVsMcpDemoService demoService;

    @Resource
    private McpClient mcpClient;

    /**
     * 获取 MCP 状态
     */
    @GetMapping("/status")
    public Map<String, Object> getStatus() {
        boolean mcpRunning = mcpClient.isRunning();
        return Map.of(
                "mcpServerRunning", mcpRunning,
                "message", mcpRunning ? "MCP Server 运行中" : "MCP Server 未运行，请先安装依赖并启动"
        );
    }

    /**
     * 获取对比说明
     */
    @GetMapping("/info")
    public Map<String, Object> getInfo() {
        return Map.of(
                "title", "Tools vs MCP 对比演示",
                "description", "展示 LangChain4J Tools 和 MCP 的不同实现方式",
                "tools", Map.of(
                        "description", "应用内部直接调用 Java 方法",
                        "architecture", "同进程执行",
                        "communication", "直接方法调用",
                        "performance", "高性能（无通信开销）",
                        "coupling", "紧耦合（需要修改应用代码）",
                        "language", "仅支持 JVM 语言"
                ),
                "mcp", Map.of(
                        "description", "通过 MCP 协议调用独立进程",
                        "architecture", "独立进程（Node.js）",
                        "communication", "JSON-RPC over stdio",
                        "performance", "较低（有进程间通信开销）",
                        "coupling", "松耦合（无需修改应用代码）",
                        "language", "支持任何语言实现"
                ),
                "useCases", Map.of(
                        "tools", "应用内部的能力扩展，性能敏感的场景",
                        "mcp", "连接外部服务，跨语言集成，插件化架构"
                )
        );
    }

    /**
     * 演示 1：Tools 方式写入文件
     */
    @PostMapping("/tools/write")
    public DemoResult demoToolsWrite(@RequestBody FileRequest request) {
        log.info("收到 Tools 写入请求: {}", request);
        return demoService.demoToolsWrite(request.getFilePath(), request.getContent());
    }

    /**
     * 演示 2：MCP 方式写入文件
     */
    @PostMapping("/mcp/write")
    public DemoResult demoMcpWrite(@RequestBody FileRequest request) {
        log.info("收到 MCP 写入请求: {}", request);
        return demoService.demoMcpWrite(request.getFilePath(), request.getContent());
    }

    /**
     * 演示 3：Tools 方式读取文件
     */
    @PostMapping("/tools/read")
    public DemoResult demoToolsRead(@RequestBody FileRequest request) {
        log.info("收到 Tools 读取请求: {}", request);
        return demoService.demoToolsRead(request.getFilePath());
    }

    /**
     * 演示 4：MCP 方式读取文件
     */
    @PostMapping("/mcp/read")
    public DemoResult demoMcpRead(@RequestBody FileRequest request) {
        log.info("收到 MCP 读取请求: {}", request);
        return demoService.demoMcpRead(request.getFilePath());
    }

    /**
     * 演示 5：并行对比
     */
    @PostMapping("/compare")
    public ComparisonResult compare(@RequestBody FileRequest request) {
        log.info("收到对比请求: {}", request);
        return demoService.compare(request.getFilePath(), request.getContent());
    }

    /**
     * 演示 6：性能压测
     */
    @PostMapping("/performance-test")
    public ComparisonResult performanceTest(@RequestParam(defaultValue = "10") int iterations) {
        log.info("收到性能压测请求，迭代次数: {}", iterations);
        return demoService.performanceTest(iterations);
    }

    /**
     * 文件请求对象
     */
    @Data
    public static class FileRequest {
        private String filePath;
        private String content;
    }
}
