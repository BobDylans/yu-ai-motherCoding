# LangChain4J 学习导航文档

> 本文档为 yu-ai-code-mother 项目的 LangChain4J 学习指南，按照代码执行流程和学习难度递进组织。

---

## 📚 目录

1. [快速导航](#快速导航)
2. [核心概念](#核心概念)
3. [学习路径](#学习路径)
4. [详细模块说明](#详细模块说明)
5. [完整流程图](#完整流程图)
6. [常见问题](#常见问题)

---

## 快速导航

### 🎯 按学习顺序

| 序号 | 模块 | 文件 | 难度 | 学习时间 |
|------|------|------|------|---------|
| 1 | JSON 配置 | `config/JsonConfig.java` | ⭐ | 10 分钟 |
| 2 | 模型配置 | `config/StreamingChatModelConfig.java` | ⭐⭐ | 15 分钟 |
| 3 | 推理模型配置 | `config/ReasoningStreamingChatModelConfig.java` | ⭐⭐ | 15 分钟 |
| 4 | 路由模型配置 | `config/RoutingAiModelConfig.java` | ⭐⭐ | 10 分钟 |
| 5 | Redis 记忆配置 | `config/RedisChatMemoryStoreConfig.java` | ⭐⭐ | 15 分钟 |
| 6 | 对话历史服务 | `service/impl/ChatHistoryServiceImpl.java` | ⭐⭐⭐ | 30 分钟 |
| 7 | 输入护轨 | `ai/guardrail/PromptSafetyInputGuardrail.java` | ⭐⭐ | 20 分钟 |
| 8 | 输出护轨 | `ai/guardrail/RetryOutputGuardrail.java` | ⭐⭐ | 15 分钟 |
| 9 | 工具管理 | `ai/tools/ToolManager.java` | ⭐⭐⭐ | 25 分钟 |
| 10 | 服务接口 | `ai/AiCodeGeneratorService.java` | ⭐⭐⭐ | 20 分钟 |
| 11 | 服务工厂 | `ai/AiCodeGeneratorServiceFactory.java` | ⭐⭐⭐⭐ | 40 分钟 |
| 12 | 门面类 | `core/AiCodeGeneratorFacade.java` | ⭐⭐⭐⭐ | 35 分钟 |

**总学习时间**：约 4-5 小时

---

## 核心概念

### 什么是 LangChain4J？

LangChain4J 是 Java 版本的 LangChain，用于构建 LLM（大语言模型）驱动的应用。

**核心特性**：
- 🤖 **模型集成**：支持多种 LLM（OpenAI、百度千帆等）
- 💬 **对话管理**：内置对话记忆和上下文管理
- 🛠️ **工具调用**：AI 可以主动调用外部工具
- 🛡️ **护轨机制**：输入/输出安全检查
- 🔄 **流式处理**：支持实时流式响应

### 项目中的 LangChain4J 应用

你的项目使用 LangChain4J 实现了一个**AI 代码生成系统**：

```
用户输入 → 安全检查 → AI 生成代码 → 工具调用 → 保存代码 → 返回结果
```

---

## 学习路径

### 第一阶段：基础配置（1 小时）

**目标**：理解 LangChain4J 的模型配置和初始化

#### 1. JSON 配置
- **文件**：`src/main/java/com/yupi/yuaicodemother/config/JsonConfig.java`
- **学习点**：
  - Long 类型精度丢失问题
  - Jackson 序列化器配置
  - SimpleModule 的使用

#### 2. 流式模型配置
- **文件**：`src/main/java/com/yupi/yuaicodemother/config/StreamingChatModelConfig.java`
- **学习点**：
  - `@ConfigurationProperties` 配置绑定
  - `@Scope("prototype")` 多例模式
  - `OpenAiStreamingChatModel` 构建
  - 监听器集成

#### 3. 推理模型配置
- **文件**：`src/main/java/com/yupi/yuaicodemother/config/ReasoningStreamingChatModelConfig.java`
- **学习点**：
  - 与流式模型的区别
  - 推理模型的特点
  - 工具调用支持

#### 4. 路由模型配置
- **文件**：`src/main/java/com/yupi/yuaicodemother/config/RoutingAiModelConfig.java`
- **学习点**：
  - 非流式 ChatModel
  - 快速判断和路由

#### 5. Redis 记忆配置
- **文件**：`src/main/java/com/yupi/yuaicodemother/config/RedisChatMemoryStoreConfig.java`
- **学习点**：
  - 对话记忆持久化
  - Redis 连接配置
  - TTL 生存时间

---

### 第二阶段：数据持久化（1 小时）

**目标**：理解对话历史的存储和加载机制

#### 6. 对话历史服务
- **文件**：`src/main/java/com/yupi/yuaicodemother/service/impl/ChatHistoryServiceImpl.java`
- **核心方法**：
  - `addChatMessage()`：保存消息到数据库
  - `deleteByAppId()`：删除应用的所有对话
  - `listAppChatHistoryByPage()`：分页查询对话
  - `loadChatHistoryToMemory()`：**关键方法**，加载历史到内存
  - `getQueryWrapper()`：构建查询条件

- **学习点**：
  - MyBatis-Flex 的使用
  - 游标分页实现
  - 消息类型转换（数据库 ↔ LangChain4J）
  - 权限控制

---

### 第三阶段：安全防护（45 分钟）

**目标**：理解 LangChain4J 的护轨机制

#### 7. 输入护轨
- **文件**：`src/main/java/com/yupi/yuaicodemother/ai/guardrail/PromptSafetyInputGuardrail.java`
- **四层检查**：
  1. 长度检查（≤ 1000 字）
  2. 空值检查
  3. 敏感词检查
  4. 注入攻击检查（正则表达式）

- **学习点**：
  - `InputGuardrail` 接口实现
  - 正则表达式的使用
  - Prompt 注入攻击防护

#### 8. 输出护轨
- **文件**：`src/main/java/com/yupi/yuaicodemother/ai/guardrail/RetryOutputGuardrail.java`
- **三层检查**：
  1. 内容完整性检查
  2. 长度检查
  3. 敏感信息检查

- **学习点**：
  - `OutputGuardrail` 接口实现
  - `reprompt()` 重新生成机制
  - 敏感信息过滤

---

### 第四阶段：工具和服务（1.5 小时）

**目标**：理解工具调用和 AI 服务的构建

#### 9. 工具管理
- **文件**：`src/main/java/com/yupi/yuaicodemother/ai/tools/ToolManager.java`
- **学习点**：
  - 工具的注册和管理
  - `@PostConstruct` 初始化
  - 工具的获取和调用

- **可用工具**：
  - `FileReadTool`：读取文件
  - `FileWriteTool`：写入文件
  - `FileModifyTool`：修改文件
  - `FileDeleteTool`：删除文件
  - `FileDirReadTool`：读取目录
  - `ExitTool`：退出工具

#### 10. 服务接口
- **文件**：`src/main/java/com/yupi/yuaicodemother/ai/AiCodeGeneratorService.java`
- **学习点**：
  - `@SystemMessage` 系统提示词
  - `@UserMessage` 用户消息
  - `@MemoryId` 记忆隔离
  - 同步和流式方法
  - `TokenStream` 工具调用流

#### 11. 服务工厂（核心）
- **文件**：`src/main/java/com/yupi/yuaicodemother/ai/AiCodeGeneratorServiceFactory.java`
- **核心功能**：
  - 缓存管理（Caffeine）
  - 根据类型创建不同的 AI 服务
  - 记忆加载
  - 工具注册
  - 护轨集成

- **学习点**：
  - `AiServices.builder()` 构建 AI 服务
  - 多例模式解决并发
  - 缓存策略
  - 工具调用配置
  - 记忆提供者

---

### 第五阶段：完整集成（1 小时）

**目标**：理解完整的请求处理流程

#### 12. 门面类
- **文件**：`src/main/java/com/yupi/yuaicodemother/core/AiCodeGeneratorFacade.java`
- **核心方法**：
  - `generateAndSaveCode()`：同步生成并保存
  - `generateAndSaveCodeStream()`：流式生成并保存
  - `processTokenStream()`：处理工具调用流
  - `processCodeStream()`：处理代码流

- **学习点**：
  - 流式处理（Flux）
  - 工具调用事件处理
  - 代码解析和保存
  - 异常处理

---

## 详细模块说明

### 📁 目录结构

```
src/main/java/com/yupi/yuaicodemother/
├── config/                          # 配置层
│   ├── JsonConfig.java              # JSON 序列化配置
│   ├── StreamingChatModelConfig.java # 流式模型配置
│   ├── ReasoningStreamingChatModelConfig.java # 推理模型配置
│   ├── RoutingAiModelConfig.java    # 路由模型配置
│   └── RedisChatMemoryStoreConfig.java # Redis 记忆配置
│
├── ai/                              # AI 核心层
│   ├── AiCodeGeneratorService.java  # 服务接口
│   ├── AiCodeGeneratorServiceFactory.java # 服务工厂（核心）
│   ├── guardrail/                   # 护轨层
│   │   ├── PromptSafetyInputGuardrail.java # 输入护轨
│   │   └── RetryOutputGuardrail.java # 输出护轨
│   ├── tools/                       # 工具层
│   │   ├── ToolManager.java         # 工具管理器
│   │   ├── BaseTool.java            # 工具基类
│   │   ├── FileReadTool.java        # 文件读取工具
│   │   ├── FileWriteTool.java       # 文件写入工具
│   │   └── ...                      # 其他工具
│   └── model/                       # 数据模型
│       ├── HtmlCodeResult.java      # HTML 结果
│       ├── MultiFileCodeResult.java # 多文件结果
│       └── message/                 # 消息类型
│
├── core/                            # 业务核心层
│   ├── AiCodeGeneratorFacade.java   # 门面类（核心）
│   ├── parser/                      # 代码解析
│   └── saver/                       # 代码保存
│
└── service/                         # 业务服务层
    ├── ChatHistoryService.java      # 对话历史接口
    └── impl/
        └── ChatHistoryServiceImpl.java # 对话历史实现
```

### 🔄 数据流向

```
HTTP 请求
    ↓
Controller 接收请求
    ↓
AiCodeGeneratorFacade.generateAndSaveCodeStream()
    ↓
AiCodeGeneratorServiceFactory.getAiCodeGeneratorService()
    ↓
创建 AiServices：
    ├─ 加载 ChatModel（普通模型）
    ├─ 加载 StreamingChatModel（流式模型）
    ├─ 加载 ChatMemory（对话记忆）
    │   └─ ChatHistoryService.loadChatHistoryToMemory()
    │       └─ 从 Redis 加载历史消息
    ├─ 注册 Tools（工具）
    ├─ 添加 InputGuardrails（输入护轨）
    └─ 配置 OutputGuardrails（输出护轨）
    ↓
调用 service.generateVueProjectCodeStream()
    ↓
LangChain4J 处理：
    ├─ InputGuardrail 验证输入
    ├─ 加载 SystemMessage 系统提示词
    ├─ 调用 OpenAI API
    ├─ 处理工具调用请求
    ├─ 执行工具（文件操作）
    └─ 流式返回 Token
    ↓
processTokenStream() 处理流：
    ├─ 收集部分响应
    ├─ 处理工具请求
    ├─ 处理工具执行结果
    └─ 构建 Vue 项目
    ↓
Flux<String> 返回给前端
    ↓
前端接收并显示结果
```

---

## 完整流程图

### 1. 初始化流程

```
应用启动
    ↓
Spring 加载配置类
    ├─ JsonConfig：配置 JSON 序列化
    ├─ StreamingChatModelConfig：创建流式模型 Bean
    ├─ ReasoningStreamingChatModelConfig：创建推理模型 Bean
    ├─ RoutingAiModelConfig：创建路由模型 Bean
    └─ RedisChatMemoryStoreConfig：创建 Redis 记忆存储 Bean
    ↓
AiCodeGeneratorServiceFactory 初始化
    ├─ 创建 Caffeine 缓存
    └─ 准备服务创建工厂
```

### 2. 请求处理流程

```
用户发送消息
    ↓
✅ PromptSafetyInputGuardrail 验证输入
    ├─ 长度检查
    ├─ 空值检查
    ├─ 敏感词检查
    └─ 注入攻击检查
    ↓
❌ 验证失败 → 返回错误
✅ 验证通过 ↓
    ↓
AiCodeGeneratorServiceFactory 获取或创建服务
    ├─ 检查缓存
    ├─ 加载对话历史
    │   └─ ChatHistoryService.loadChatHistoryToMemory()
    │       └─ 从数据库查询最近 N 条消息
    │       └─ 转换为 LangChain4J 消息对象
    │       └─ 加载到 MessageWindowChatMemory
    ├─ 注册工具
    ├─ 添加护轨
    └─ 构建 AiServices
    ↓
调用 AI 服务生成代码
    ├─ 发送请求到 OpenAI API
    ├─ 接收流式响应
    ├─ 处理工具调用
    │   ├─ 工具请求：AI 要求执行工具
    │   ├─ 工具执行：ToolManager 执行工具
    │   └─ 工具结果：返回执行结果给 AI
    └─ 继续生成代码
    ↓
processTokenStream() 处理流
    ├─ 收集代码片段
    ├─ 发送给前端
    └─ 完成后保存代码
    ↓
ChatHistoryService.addChatMessage()
    ├─ 保存用户消息
    └─ 保存 AI 响应
    ↓
返回结果给用户
```

### 3. 对话记忆流程

```
第一次对话
    ↓
加载对话历史（为空）
    ↓
用户：生成登录页面
AI：生成代码
    ↓
保存到数据库
    ├─ ChatHistory: appId=1, message=生成登录页面, type=user
    └─ ChatHistory: appId=1, message=<生成的代码>, type=ai
    ↓
第二次对话
    ↓
加载对话历史
    ├─ 查询数据库：SELECT * FROM chat_history WHERE appId=1 LIMIT 20
    ├─ 获得 2 条消息
    └─ 转换为 LangChain4J 消息对象
    ↓
用户：修改样式
AI：基于前面的代码，修改样式
    ↓
保存新消息
    ├─ ChatHistory: appId=1, message=修改样式, type=user
    └─ ChatHistory: appId=1, message=<修改后的代码>, type=ai
```

---

## 常见问题

### Q1: 为什么要使用多例模式（Prototype）？

**A**: 流式模型在并发场景下，如果使用单例会导致状态混乱。多例模式确保每个请求都有独立的模型实例。

```java
@Scope("prototype")  // 每次获取都创建新实例
public StreamingChatModel streamingChatModelPrototype() { ... }
```

### Q2: 对话记忆是如何隔离的？

**A**: 通过 `appId` 和 `memoryId` 隔离：

```java
MessageWindowChatMemory chatMemory = MessageWindowChatMemory
    .builder()
    .id(appId)  // 使用 appId 作为记忆 ID
    .chatMemoryStore(redisChatMemoryStore)
    .maxMessages(20)
    .build();
```

### Q3: 为什么输出护轨被注释了？

**A**: 流式输出是逐 Token 返回的，无法等待完整响应后再验证。输出护轨适合同步调用。

### Q4: 工具调用是如何工作的？

**A**: 
1. AI 识别需要调用工具
2. 返回工具请求（名称、参数）
3. ToolManager 执行工具
4. 返回执行结果给 AI
5. AI 继续生成响应

### Q5: 如何添加新的工具？

**A**: 
1. 继承 `BaseTool`
2. 实现工具逻辑
3. 添加 `@Component` 注解
4. ToolManager 会自动注册

### Q6: 如何自定义护轨？

**A**: 
1. 实现 `InputGuardrail` 或 `OutputGuardrail` 接口
2. 重写 `validate()` 方法
3. 在 AiServices 中添加：`.inputGuardrails(new MyGuardrail())`

### Q7: 缓存策略是什么？

**A**: 使用 Caffeine 缓存 AI 服务实例：
- 最大缓存 1000 个实例
- 写入后 30 分钟过期
- 访问后 10 分钟过期

### Q8: 如何处理 AI 生成失败？

**A**: 
- InputGuardrail 拦截不安全的输入
- OutputGuardrail 验证输出质量
- 异常处理确保系统稳定性

---

## 学习建议

### 📖 推荐学习顺序

1. **第一天**：学习配置层（1-5）
   - 理解 LangChain4J 的基本配置
   - 了解模型和记忆的初始化

2. **第二天**：学习数据层（6）
   - 理解对话历史的存储和加载
   - 掌握 MyBatis-Flex 的使用

3. **第三天**：学习安全层（7-8）
   - 理解护轨机制
   - 学习 Prompt 注入防护

4. **第四天**：学习工具和服务（9-11）
   - 理解工具调用机制
   - 掌握 AiServices 的构建

5. **第五天**：学习完整流程（12）
   - 理解流式处理
   - 掌握完整的请求处理流程

### 💻 实践建议

1. **修改护轨**：添加更多的敏感词或检查规则
2. **添加工具**：实现新的工具类
3. **调试流程**：在各个关键点添加日志
4. **性能优化**：调整缓存策略和记忆大小

### 📚 相关资源

- [LangChain4J 官方文档](https://docs.langchain4j.dev/)
- [OpenAI API 文档](https://platform.openai.com/docs/)
- [MyBatis-Flex 文档](https://mybatis-flex.easy-query.com/)
- [Spring Boot 官方文档](https://spring.io/projects/spring-boot)

---

## 总结

这个项目展示了如何使用 LangChain4J 构建一个**完整的 AI 代码生成系统**，涵盖了：

✅ 模型配置和初始化
✅ 对话记忆管理
✅ 安全防护机制
✅ 工具调用
✅ 流式处理
✅ 完整的请求处理流程

通过学习这个项目，你将掌握 LangChain4J 的核心概念和最佳实践！

---

**最后更新**：2026-01-06
**作者**：Cascade AI Assistant
