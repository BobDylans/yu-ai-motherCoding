# Tools vs MCP 演示指南

## 📖 概述

本演示展示了 LangChain4J 中 **Tools** 和 **MCP (Model Context Protocol)** 两种不同的能力扩展方式。

## 🎯 核心区别

| 特性 | Tools | MCP |
|------|-------|-----|
| **架构** | 应用内部 | 独立进程 |
| **通信** | 直接方法调用 | JSON-RPC over stdio |
| **性能** | 高（无通信开销） | 低（进程间通信） |
| **耦合** | 紧耦合 | 松耦合 |
| **语言** | JVM 语言 | 任何语言 |
| **部署** | 单进程 | 多进程 |

## 🚀 快速开始

### 1. 安装 MCP Server 依赖

```bash
cd mcp-server
npm install
```

### 2. 启动 Spring Boot 应用

MCP Server 会自动启动（通过 `@PostConstruct`）

### 3. 验证 MCP Server 状态

```bash
GET http://localhost:8123/api/mcp-demo/status
```

响应：
```json
{
  "mcpServerRunning": true,
  "message": "MCP Server 运行中"
}
```

## 📊 演示接口

### 1. 获取对比说明

```bash
GET http://localhost:8123/api/mcp-demo/info
```

### 2. Tools 方式写入文件

```bash
POST http://localhost:8123/api/mcp-demo/tools/write
Content-Type: application/json

{
  "filePath": "demo/test.txt",
  "content": "Hello from Tools"
}
```

响应：
```json
{
  "method": "Tools",
  "operation": "write",
  "filePath": "demo/test.txt",
  "duration": 5,
  "success": true,
  "message": "✅ Tools: 文件写入成功"
}
```

### 3. MCP 方式写入文件

```bash
POST http://localhost:8123/api/mcp-demo/mcp/write
Content-Type: application/json

{
  "filePath": "demo/test.txt",
  "content": "Hello from MCP"
}
```

响应：
```json
{
  "method": "MCP",
  "operation": "write",
  "filePath": "demo/test.txt",
  "duration": 15,
  "success": true,
  "message": "✅ MCP: 文件写入成功"
}
```

### 4. 并行对比

```bash
POST http://localhost:8123/api/mcp-demo/compare
Content-Type: application/json

{
  "filePath": "demo/comparison",
  "content": "Test content for comparison"
}
```

响应：
```json
{
  "toolsResult": {
    "method": "Tools",
    "duration": 5,
    "success": true,
    "message": "✅ Tools: 文件写入成功"
  },
  "mcpResult": {
    "method": "MCP",
    "duration": 15,
    "success": true,
    "message": "✅ MCP: 文件写入成功"
  },
  "speedRatio": 3.0,
  "conclusion": "MCP 比 Tools 慢 3.00 倍（Tools: 5ms, MCP: 15ms）"
}
```

### 5. 性能压测

```bash
POST http://localhost:8123/api/mcp-demo/performance-test?iterations=100
```

## 🔍 架构对比

### Tools 架构

```
用户请求
    ↓
Controller
    ↓
Service
    ↓
FileWriteTool.execute()  ← 直接方法调用
    ↓
文件系统
```

**特点**：
- 同进程执行
- 低延迟（微秒级）
- 紧耦合
- 需要修改应用代码

### MCP 架构

```
用户请求
    ↓
Controller
    ↓
Service
    ↓
McpClient.callTool()
    ↓ (stdio 通信)
Node.js MCP Server
    ↓
文件系统
```

**特点**：
- 跨进程执行
- 高延迟（毫秒级）
- 松耦合
- 无需修改应用代码

## 💡 使用场景

### 适合使用 Tools 的场景

1. **性能敏感**：需要高性能的场景
2. **应用内部**：能力在应用内部实现
3. **简单集成**：不需要跨语言
4. **紧密集成**：与应用逻辑紧密相关

### 适合使用 MCP 的场景

1. **外部服务**：连接外部系统或服务
2. **跨语言**：需要使用其他语言实现的能力
3. **插件化**：需要动态加载/卸载能力
4. **隔离性**：需要进程隔离
5. **标准化**：使用标准协议便于维护

## 🎓 学习要点

### 1. 性能差异

- Tools 通常比 MCP 快 3-10 倍
- MCP 的开销主要来自进程间通信

### 2. 架构差异

- Tools 是 LangChain4J 的内部机制
- MCP 是 Anthropic 提出的标准协议

### 3. 扩展性差异

- Tools 需要修改应用代码
- MCP 可以动态添加新能力

## 🔧 故障排查

### MCP Server 未启动

**症状**：
```json
{
  "mcpServerRunning": false,
  "message": "MCP Server 未运行"
}
```

**解决方案**：
1. 检查 `mcp-server` 目录是否存在
2. 检查是否已运行 `npm install`
3. 检查 Node.js 是否已安装（需要 18+）
4. 查看应用日志中的错误信息

### 文件写入失败

**可能原因**：
1. 文件路径不存在（会自动创建）
2. 权限不足
3. 磁盘空间不足

## 📚 参考资料

- [LangChain4J 官方文档](https://docs.langchain4j.dev/)
- [MCP 协议规范](https://modelcontextprotocol.io/)
- [项目架构文档](PROJECT_INSIGHTS_AND_ARCHITECTURE.md)

## 🎉 总结

通过本演示，你应该理解：

1. **Tools** 适合应用内部的高性能能力扩展
2. **MCP** 适合连接外部服务和跨语言集成
3. 两者可以共存，根据场景选择合适的方式
4. 性能和灵活性之间需要权衡

---

**提示**：这是一个学习演示项目，生产环境中需要考虑更多因素（错误处理、安全性、监控等）。
