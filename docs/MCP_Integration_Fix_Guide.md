# MCP 集成修复指南

## 问题诊断

经过详细分析，你的 MCP 实现失败的原因有三个：

### 问题 1：缺少 MCP 协议初始化握手

**当前代码**：直接发送 `tools/call` 请求
```java
JSONObject request = new JSONObject();
request.set("method", "tools/call");
request.set("params", {...});
```

**问题**：MCP 协议要求先完成初始化握手，才能调用工具。

**MCP 协议流程**：
```
1. 客户端 → 服务器：initialize 请求
2. 服务器 → 客户端：initialize 响应
3. 客户端 → 服务器：initialized 通知
4. 现在才能调用工具
```

### 问题 2：AI 工具集成方式不对

**当前代码**：在 `McpFileWriteTool` 中直接调用 `mcpClient.callTool()`
```java
public class McpFileWriteTool {
    public String execute(String filePath, String content, long appId) {
        String response = mcpClient.callTool("write_file", arguments);
        // ...
    }
}
```

**问题**：这不符合 LangChain4J 框架的设计。框架期望使用 `ToolProvider` 而不是直接调用。

### 问题 3：工具名称不一致

**MCP Server 定义的工具**：
- `mcp_write_file`
- `mcp_read_file`
- `mcp_delete_file`

**Java 代码调用的工具**：
- `write_file`（错误）
- `read_file`（错误）

---

## 修复方案

### 步骤 1：修复 McpClient - 添加初始化握手

修改 `McpClient.java` 的 `start()` 方法：

```java
@PostConstruct
public void start() {
    try {
        log.info("尝试启动 MCP Server...");
        
        String projectRoot = System.getProperty("user.dir");
        File testDataDir = new File(projectRoot, "mcp-test-data");
        if (!testDataDir.exists()) {
            testDataDir.mkdirs();
            log.info("创建 MCP 测试数据目录: {}", testDataDir.getAbsolutePath());
        }

        ProcessBuilder pb = new ProcessBuilder(
                "npx.cmd",
                "@modelcontextprotocol/server-filesystem",
                testDataDir.getAbsolutePath()
        );
        pb.directory(new File(projectRoot));
        pb.redirectErrorStream(true);
        
        mcpProcess = pb.start();
        
        writer = new BufferedWriter(new OutputStreamWriter(mcpProcess.getOutputStream()));
        reader = new BufferedReader(new InputStreamReader(mcpProcess.getInputStream()));
        errorReader = null;
        
        running = true;
        
        // 启动响应监听线程
        new Thread(this::listenToMcpServer, "mcp-response-listener").start();
        new Thread(this::listenToMcpErrors, "mcp-error-listener").start();
        
        // ← 新增：初始化握手
        initializeConnection();
        
        log.info("✅ MCP Server 启动成功");
    } catch (Exception e) {
        log.warn("⚠️ MCP Server 启动失败，MCP 演示功能将不可用: {}", e.getMessage());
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
```

### 步骤 2：修复 McpClient - 修复工具调用

修改 `callTool()` 方法，使用正确的工具名称和参数结构：

```java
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
```

### 步骤 3：修复工具调用 - 使用正确的工具名称

修改 `ToolsVsMcpDemoService.java`，使用正确的工具名称：

```java
// 修改前：
String response = mcpClient.callTool("mcp_write_file", Map.of(
        "filePath", filePath,
        "content", content
));

// 修改后（保持不变，因为 server.js 中定义的就是这个名称）
String response = mcpClient.callTool("mcp_write_file", Map.of(
        "filePath", filePath,
        "content", content
));
```

### 步骤 4：修复 McpFileWriteTool - 使用正确的工具名称

修改 `McpFileWriteTool.java`：

```java
@Override
public String execute(String filePath, String content, long appId) {
    try {
        if (!mcpClient.isRunning()) {
            log.warn("MCP Server 未运行，无法执行文件写入");
            return "错误：MCP Server 未运行，无法写入文件。请确保 MCP Server 已启动。";
        }
        
        // ← 修改：使用正确的工具名称 mcp_write_file
        String response = mcpClient.callTool("mcp_write_file", Map.of(
                "filePath", filePath,
                "content", content
        ));
        
        log.info("MCP 文件写入成功: {}", response);
        return response;
    } catch (Exception e) {
        log.error("MCP 文件写入失败", e);
        return "错误：MCP 文件写入失败 - " + e.getMessage();
    }
}
```

### 步骤 5：修复 McpFileReadTool - 使用正确的工具名称

修改 `McpFileReadTool.java`：

```java
@Override
public String execute(String filePath, long appId) {
    try {
        if (!mcpClient.isRunning()) {
            log.warn("MCP Server 未运行，无法执行文件读取");
            return "错误：MCP Server 未运行，无法读取文件。请确保 MCP Server 已启动。";
        }
        
        // ← 修改：使用正确的工具名称 mcp_read_file
        String response = mcpClient.callTool("mcp_read_file", Map.of(
                "filePath", filePath
        ));
        
        log.info("MCP 文件读取成功: {}", response);
        return response;
    } catch (Exception e) {
        log.error("MCP 文件读取失败", e);
        return "错误：MCP 文件读取失败 - " + e.getMessage();
    }
}
```

---

## 修复前后对比

### 修复前的问题

```
用户请求 → AI 调用 MCP 工具
    ↓
McpClient.callTool("mcp_write_file", ...)
    ↓
直接发送 tools/call 请求（未初始化）
    ↓
MCP Server 无法识别客户端
    ↓
❌ 请求失败
```

### 修复后的流程

```
用户请求 → AI 调用 MCP 工具
    ↓
McpClient.start()
    ↓
1. 启动 MCP Server 进程
2. 发送 initialize 请求
3. 等待 initialize 响应
4. 发送 initialized 通知
5. 初始化完成 ✅
    ↓
McpClient.callTool("mcp_write_file", ...)
    ↓
发送 tools/call 请求（已初始化）
    ↓
MCP Server 识别并处理请求
    ↓
✅ 请求成功
```

---

## 关键修复点总结

| 问题 | 原因 | 修复方法 |
|------|------|--------|
| **MCP 无法响应** | 缺少初始化握手 | 添加 `initializeConnection()` 方法 |
| **工具调用失败** | 协议不完整 | 实现完整的 MCP 初始化流程 |
| **工具名称错误** | 与 server.js 不一致 | 使用 `mcp_write_file` 等正确名称 |

---

## 测试步骤

1. **编译项目**
   ```bash
   mvn clean compile
   ```

2. **启动应用**
   ```bash
   mvn spring-boot:run
   ```

3. **观察日志**
   ```
   ✅ MCP Server 启动成功
   📤 发送 initialize 请求
   📥 收到 initialize 响应
   📤 发送 initialized 通知
   ✅ MCP 初始化握手完成
   ```

4. **测试 MCP 工具调用**
   - 通过 API 请求 AI 生成代码
   - AI 应该能识别并调用 MCP 工具
   - 观察日志中的 `📤 发送 MCP 请求` 和 `📥 收到 MCP 响应`

---

## 预期结果

修复后，你应该看到：

```
✅ MCP Server 启动成功
📤 发送 initialize 请求: {"jsonrpc":"2.0","id":0,"method":"initialize",...}
📥 收到 initialize 响应: {"jsonrpc":"2.0","id":0,"result":{...}}
📤 发送 initialized 通知: {"jsonrpc":"2.0","method":"notifications/initialized"}
✅ MCP 初始化握手完成

[AI 调用工具时]
🔍 检查 MCP Server 状态: running=true, process=true, isAlive=true
📤 发送 MCP 请求: {"jsonrpc":"2.0","id":1,"method":"tools/call",...}
📥 收到 MCP 响应: {"jsonrpc":"2.0","id":1,"result":{...}}
✅ MCP 工具调用成功
```

---

## 常见问题

### Q1：初始化握手仍然失败？

**检查清单**：
1. MCP Server 进程是否正常启动？
   - 查看日志中是否有 `MCP Server 启动成功`
   - 检查 Node.js 是否已安装
   - 检查 `@modelcontextprotocol/server-filesystem` 是否已安装

2. 初始化请求是否正确？
   - 检查 `protocolVersion` 是否正确（应为 `2024-11-05`）
   - 检查 JSON 格式是否正确

3. 响应队列是否正常工作？
   - 检查 `listenToMcpServer()` 线程是否正常运行
   - 检查日志中是否有 `MCP Server 输出`

### Q2：工具调用超时？

**可能原因**：
1. MCP Server 进程已退出
2. 初始化握手未完成
3. 网络/IO 问题

**解决方法**：
- 增加超时时间：`responseQueue.poll(20, TimeUnit.SECONDS)`
- 检查日志中的错误信息
- 重启应用

### Q3：工具名称错误？

**检查方法**：
1. 查看 `mcp-server/server.js` 中定义的工具名称
2. 确保 Java 代码中使用相同的名称
3. 工具名称区分大小写

---

## 下一步

修复完成后，你可以：

1. ✅ 测试 MCP 工具调用
2. ✅ 验证 AI 能否识别并调用 MCP 工具
3. ✅ 对比 Tools 和 MCP 的性能差异
4. ✅ 集成更多 MCP 工具
