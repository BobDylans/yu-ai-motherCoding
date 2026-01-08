package com.yupi.yuaicodemother.mcp.client;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.*;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP 客户端
 * 用于与 MCP Server 通信
 */
@Component
@Slf4j
public class McpClient {

    private Process mcpProcess;
    private BufferedWriter writer;
    private BufferedReader reader;
    private BufferedReader errorReader;
    private final BlockingQueue<String> responseQueue = new LinkedBlockingQueue<>();
    private final AtomicInteger requestId = new AtomicInteger(1);
    private volatile boolean running = false;

    /**
     * 启动 MCP Server
     */
    @PostConstruct
    public void start() {
        try {
            log.info("尝试启动 MCP Server...");
            
            // 构建 MCP Server 路径
            String projectRoot = System.getProperty("user.dir");
            
            // 创建测试数据目录
            File testDataDir = new File(projectRoot, "mcp-test-data");
            if (!testDataDir.exists()) {
                testDataDir.mkdirs();
                log.info("创建 MCP 测试数据目录: {}", testDataDir.getAbsolutePath());
            }

            // 启动官方 filesystem MCP Server
            // 使用 npx.cmd 直接调用，避免 cmd /c 的参数解析问题
            ProcessBuilder pb = new ProcessBuilder(
                    "npx.cmd",
                    "@modelcontextprotocol/server-filesystem",
                    testDataDir.getAbsolutePath()
            );
            pb.directory(new File(projectRoot));
            // 将标准错误重定向到标准输出，统一处理
            pb.redirectErrorStream(true);
            
            mcpProcess = pb.start();
            
            writer = new BufferedWriter(new OutputStreamWriter(mcpProcess.getOutputStream()));
            reader = new BufferedReader(new InputStreamReader(mcpProcess.getInputStream()));
            // 由于 redirectErrorStream(true)，errorReader 不再需要单独处理
            errorReader = null;
            
            running = true;
            
            // 启动响应监听线程
            new Thread(this::listenToMcpServer, "mcp-response-listener").start();
            
            // 启动错误日志监听线程
            new Thread(this::listenToMcpErrors, "mcp-error-listener").start();
            
            // 初始化 MCP 连接（握手）
            initializeConnection();
            
            log.info("✅ MCP Server 启动成功");
        } catch (Exception e) {
            log.warn("⚠️ MCP Server 启动失败，MCP 演示功能将不可用: {}", e.getMessage());
            log.warn("这不影响应用的其他功能，如需使用 MCP 演示，请确保:");
            log.warn("1. 已安装 Node.js 18+");
            log.warn("2. 已运行 cd mcp-server && npm install");
        }
    }

    /**
     * 初始化 MCP 连接（握手）
     */
    private void initializeConnection() throws Exception {
        log.info("开始 MCP 初始化握手...");
        
        // 1. 发送 initialize 请求
        JSONObject initRequest = new JSONObject();
        initRequest.set("jsonrpc", "2.0");
        initRequest.set("id", 0);
        initRequest.set("method", "initialize");
        
        JSONObject params = new JSONObject();
        params.set("protocolVersion", "2024-11-05");
        params.set("capabilities", new JSONObject());
        params.set("clientInfo", new JSONObject()
                .set("name", "yu-ai-code-mother")
                .set("version", "1.0.0"));
        initRequest.set("params", params);
        
        log.info("📤 发送 initialize 请求: {}", initRequest.toString());
        
        synchronized (writer) {
            writer.write(initRequest.toString());
            writer.newLine();
            writer.flush();
        }
        
        // 2. 等待 initialize 响应
        log.info("⏳ 等待 initialize 响应...");
        String initResponse = responseQueue.poll(5, TimeUnit.SECONDS);
        if (initResponse == null) {
            throw new RuntimeException("MCP Server 初始化失败：未收到 initialize 响应");
        }
        
        log.info("📥 收到 initialize 响应: {}", initResponse);
        
        // 3. 发送 initialized 通知
        JSONObject notifyRequest = new JSONObject();
        notifyRequest.set("jsonrpc", "2.0");
        notifyRequest.set("method", "notifications/initialized");
        
        log.info("📤 发送 initialized 通知: {}", notifyRequest.toString());
        
        synchronized (writer) {
            writer.write(notifyRequest.toString());
            writer.newLine();
            writer.flush();
        }
        
        log.info("✅ MCP 初始化握手完成");
    }

    /**
     * 调用 MCP 工具
     */
    public String callTool(String toolName, Map<String, Object> arguments) throws Exception {
        log.info("🔍 检查 MCP Server 状态: running={}, process={}, isAlive={}", 
                running, mcpProcess != null, mcpProcess != null && mcpProcess.isAlive());
        
        if (!running || mcpProcess == null || !mcpProcess.isAlive()) {
            throw new IllegalStateException("MCP Server 未运行");
        }
        
        int id = requestId.getAndIncrement();
        
        // 构建 JSON-RPC 请求
        JSONObject request = new JSONObject();
        request.set("jsonrpc", "2.0");
        request.set("id", id);
        request.set("method", "tools/call");
        
        JSONObject params = new JSONObject();
        params.set("name", toolName);
        params.set("arguments", arguments);
        request.set("params", params);
        
        String requestStr = request.toString();
        log.info("📤 发送 MCP 请求: {}", requestStr);
        
        // 发送请求
        synchronized (writer) {
            writer.write(requestStr);
            writer.newLine();
            writer.flush();
        }
        
        log.info("⏳ 等待 MCP Server 响应...");
        // 等待响应（超时 10 秒）
        String response = responseQueue.poll(10, TimeUnit.SECONDS);
        if (response == null) {
            log.error("❌ MCP 请求超时！当前队列大小: {}", responseQueue.size());
            throw new TimeoutException("MCP 请求超时");
        }
        
        log.info("📥 收到 MCP 响应: {}", response);
        return response;
    }

    /**
     * 监听 MCP Server 的响应
     */
    private void listenToMcpServer() {
        try {
            log.info("开始监听 MCP Server 响应...");
            String line;
            while (running && (line = reader.readLine()) != null) {
                log.info("MCP Server 输出: {}", line);
                // 只有 JSON-RPC 响应才放入队列
                if (line.trim().startsWith("{")) {
                    responseQueue.offer(line);
                }
            }
            log.warn("MCP Server 响应监听线程退出");
        } catch (IOException e) {
            if (running) {
                log.error("MCP Server 响应监听异常", e);
            }
        }
    }

    /**
     * 监听 MCP Server 的错误日志
     * 注意：由于使用了 redirectErrorStream(true)，错误输出已合并到标准输出
     * 此方法不再需要，但保留以避免线程启动时出错
     */
    private void listenToMcpErrors() {
        // 不再需要单独监听错误流，所有输出已合并到 listenToMcpServer
        log.debug("错误监听线程已启动，但由于 redirectErrorStream(true)，此线程不再处理数据");
    }

    /**
     * 停止 MCP Server
     */
    @PreDestroy
    public void stop() {
        running = false;
        
        if (mcpProcess != null && mcpProcess.isAlive()) {
            mcpProcess.destroy();
            try {
                if (!mcpProcess.waitFor(5, TimeUnit.SECONDS)) {
                    mcpProcess.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            log.info("MCP Server 已停止");
        }
    }

    /**
     * 检查 MCP Server 是否运行
     */
    public boolean isRunning() {
        boolean isAlive = mcpProcess != null && mcpProcess.isAlive();
        boolean result = running && mcpProcess != null && isAlive;
        
        if (!result) {
            log.warn("⚠️ MCP Server 状态检查失败: running={}, process={}, isAlive={}", 
                    running, mcpProcess != null, isAlive);
        }
        
        return result;
    }
}
