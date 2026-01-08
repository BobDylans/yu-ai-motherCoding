# LangChain4J ReAct 模式实现原理与回调机制详解

## 目录
1. [核心概念](#核心概念)
2. [ReAct 模式原理](#react-模式原理)
3. [回调机制详解](#回调机制详解)
4. [源码分析](#源码分析)
5. [完整执行流程](#完整执行流程)
6. [实战应用](#实战应用)

---

## 核心概念

### 什么是 ReAct？

**ReAct = Reasoning（推理）+ Acting（行动）**

ReAct 是一种 AI Agent 模式，通过让 AI 交替进行"思考"和"行动"来解决复杂问题。

```
思考 → 行动 → 观察 → 思考 → 行动 → ... → 最终答案
```

### 什么是回调？

**回调（Callback）** 是一种异步编程模式：
- 你提前注册一个函数
- 框架在合适的时机主动调用这个函数
- 你不需要主动轮询或等待

**对比**：
```
同步方式：你 → 调用 → 等待 → 得到结果
异步回调：你 → 注册回调 → 立即返回 → 框架在事件发生时调用你的函数
```

---

## ReAct 模式原理

### 1. 工作流程

```
用户提问
  ↓
LLM 分析问题（Thought）
  ↓
LLM 决定调用工具（Action）
  ↓
框架执行工具
  ↓
将工具结果返回给 LLM（Observation）
  ↓
LLM 基于结果继续思考
  ↓
重复直到 LLM 给出最终答案
```

### 2. 消息流示例

#### 第一轮对话

```
用户：创建一个 hello.txt 文件，内容是 "Hello World"

LLM 收到：
- System: 你是一个文件操作助手，可以使用以下工具：writeFile, readFile, mcpWriteFile...
- User: 创建一个 hello.txt 文件，内容是 "Hello World"
- Tools: [工具规范列表]

LLM 输出：
{
  "role": "assistant",
  "tool_calls": [{
    "function": {
      "name": "writeFile",
      "arguments": "{\"relativeFilePath\":\"hello.txt\",\"content\":\"Hello World\"}"
    }
  }]
}
```

#### 第二轮对话（自动触发）

```
框架执行工具：writeFile("hello.txt", "Hello World")
工具返回：✅ 文件创建成功

LLM 收到（追加到对话历史）：
- System: ...
- User: 创建一个 hello.txt 文件...
- Assistant: [tool_call: writeFile]
- Tool: ✅ 文件创建成功  ← 新增

LLM 输出（最终答案）：
{
  "role": "assistant",
  "content": "已成功创建 hello.txt 文件，内容为 \"Hello World\""
}
```

---

## 回调机制详解

### 1. 回调的类型

在 LangChain4J 中，主要有以下回调：

| 回调名称 | 触发时机 | 用途 |
|---------|---------|------|
| `onPartialResponse` | 每个 token 到达 | 流式输出 token |
| `onPartialToolExecutionRequest` | 工具调用请求生成中 | 监控工具调用过程 |
| `onCompleteToolExecutionRequest` | 工具调用请求完成 | 获取完整工具调用 |
| `onToolExecuted` | 工具执行完成 | 获取工具执行结果 |
| `onCompleteResponse` | 响应完全生成 | 处理最终结果 |
| `onRetrieved` | RAG 检索完成 | 处理检索结果 |
| `onError` | 发生错误 | 错误处理 |

### 2. 回调的执行顺序

```
start() 启动
  ↓
LLM 开始生成响应
  ↓
token 1 到达 → onPartialResponse(token1) 被调用
  ↓
token 2 到达 → onPartialResponse(token2) 被调用
  ↓
... 更多 token ...
  ↓
检测到工具调用 → onPartialToolExecutionRequest 被调用
  ↓
工具调用完成 → onCompleteToolExecutionRequest 被调用
  ↓
执行工具 → onToolExecuted 被调用
  ↓
LLM 继续生成
  ↓
... 更多 token ...
  ↓
响应完成 → onCompleteResponse 被调用
  ↓
结束
```

### 3. 为什么使用回调？

**优点**：
- ✅ **异步非阻塞**：不需要等待 LLM 完成
- ✅ **流式处理**：每个 token 到达就处理，提高用户体验
- ✅ **多阶段处理**：可以在不同阶段做不同的事
- ✅ **代码清晰**：声明式编程，易于理解

**对比轮询方式**：
```java
// ❌ 轮询方式（浪费 CPU）
while (true) {
    String token = llm.getNextToken();
    if (token != null) {
        System.out.println(token);
    }
    Thread.sleep(100);  // 浪费 CPU
}

// ✅ 回调方式（高效）
tokenStream.onPartialResponse(token -> {
    System.out.println(token);  // 框架主动调用
}).start();
```

---

## 源码分析

### 1. AiServiceTokenStream - 回调配置器

**文件**：`dev.langchain4j.service.AiServiceTokenStream`

**职责**：
- 存储回调函数
- 验证配置合法性
- 启动流式调用

**核心代码**：

```java
public class AiServiceTokenStream implements TokenStream {
    
    // 回调函数字段
    private Consumer<String> partialResponseHandler;
    private Consumer<ToolExecution> toolExecutionHandler;
    private Consumer<ChatResponse> completeResponseHandler;
    private Consumer<Throwable> errorHandler;
    private BiConsumer<Integer, ToolExecutionRequest> partialToolExecutionRequestHandler;
    
    // 链式调用方法
    @Override
    public TokenStream onPartialResponse(Consumer<String> partialResponseHandler) {
        this.partialResponseHandler = partialResponseHandler;
        this.onPartialResponseInvoked++;
        return this;  // ← 返回 this，支持链式调用
    }
    
    @Override
    public TokenStream onToolExecuted(Consumer<ToolExecution> toolExecutionHandler) {
        this.toolExecutionHandler = toolExecutionHandler;
        this.onToolExecutedInvoked++;
        return this;
    }
    
    @Override
    public TokenStream onCompleteResponse(Consumer<ChatResponse> completionHandler) {
        this.completeResponseHandler = completionHandler;
        this.onCompleteResponseInvoked++;
        return this;
    }
    
    @Override
    public TokenStream onError(Consumer<Throwable> errorHandler) {
        this.errorHandler = errorHandler;
        this.onErrorInvoked++;
        return this;
    }
    
    // 启动流式调用
    @Override
    public void start() {
        // 1. 验证配置
        validateConfiguration();
        
        // 2. 构建 ChatRequest
        ChatRequest chatRequest = ChatRequest.builder()
            .messages(messages)
            .toolSpecifications(toolSpecifications)  // ← 包含工具规范
            .build();
        
        // 3. 创建响应处理器（核心：ReAct 循环在这里实现）
        var handler = new AiServiceStreamingResponseHandler(
            chatExecutor,
            context,
            memoryId,
            partialResponseHandler,           // ← 流式 token 回调
            partialToolExecutionRequestHandler,
            completeToolExecutionRequestHandler,
            toolExecutionHandler,             // ← 工具执行回调
            completeResponseHandler,          // ← 完成响应回调
            errorHandler,                     // ← 错误处理回调
            initTemporaryMemory(context, messages),
            new TokenUsage(),
            toolSpecifications,
            toolExecutors,
            commonGuardrailParams,
            methodKey
        );
        
        // 4. 发送请求到 LLM（异步流式）
        context.streamingChatModel.chat(chatRequest, handler);
    }
    
    // 验证配置合法性
    private void validateConfiguration() {
        if (onPartialResponseInvoked != 1) {
            throw new IllegalConfigurationException(
                "onPartialResponse must be invoked on TokenStream exactly 1 time");
        }
        if (onCompleteResponseInvoked > 1) {
            throw new IllegalConfigurationException(
                "onCompleteResponse can be invoked on TokenStream at most 1 time");
        }
        if (onErrorInvoked + ignoreErrorsInvoked != 1) {
            throw new IllegalConfigurationException(
                "One of [onError, ignoreErrors] must be invoked on TokenStream exactly 1 time");
        }
    }
}
```

**关键点**：
1. 所有配置方法都返回 `this`，支持链式调用
2. 在 `start()` 前验证所有必需的回调都已设置
3. 将回调函数传递给 `AiServiceStreamingResponseHandler`

### 2. AiServiceStreamingResponseHandler - ReAct 循环核心

**文件**：`dev.langchain4j.service.AiServiceStreamingResponseHandler`

**职责**：
- 处理 LLM 的流式响应
- 实现 ReAct 循环（检测工具调用 → 执行工具 → 递归调用）
- 调用各种回调函数

**核心代码 - ReAct 循环实现**：

```java
public class AiServiceStreamingResponseHandler implements StreamingChatResponseHandler {
    
    private final Consumer<String> partialResponseHandler;
    private final Consumer<ToolExecution> toolExecutionHandler;
    private final Consumer<ChatResponse> completeResponseHandler;
    private final Consumer<Throwable> errorHandler;
    
    private final Map<String, ToolExecutor> toolExecutors;
    private final List<ToolSpecification> toolSpecifications;
    private final ChatMemory temporaryMemory;
    
    // ========== 流式 token 回调 ==========
    @Override
    public void onPartialResponse(String partialResponse) {
        // 每个 token 到达时调用
        if (hasOutputGuardrails) {
            responseBuffer.add(partialResponse);
        } else {
            partialResponseHandler.accept(partialResponse);  // ← 调用回调
        }
    }
    
    // ========== ReAct 循环的核心逻辑 ==========
    @Override
    public void onCompleteResponse(ChatResponse completeResponse) {
        AiMessage aiMessage = completeResponse.aiMessage();
        addToMemory(aiMessage);  // ← 1. 将 AI 消息加入记忆
        
        // ← 2. 检测是否有工具调用请求
        if (aiMessage.hasToolExecutionRequests()) {
            
            // ← 3. 遍历所有工具调用请求
            for (ToolExecutionRequest toolExecutionRequest : aiMessage.toolExecutionRequests()) {
                String toolName = toolExecutionRequest.name();
                ToolExecutor toolExecutor = toolExecutors.get(toolName);
                
                // ← 4. 执行工具
                String toolExecutionResult = toolExecutor.execute(toolExecutionRequest, memoryId);
                
                // ← 5. 将工具执行结果加入记忆
                ToolExecutionResultMessage toolExecutionResultMessage =
                    ToolExecutionResultMessage.from(toolExecutionRequest, toolExecutionResult);
                addToMemory(toolExecutionResultMessage);
                
                // ← 6. 触发工具执行回调
                if (toolExecutionHandler != null) {
                    ToolExecution toolExecution = ToolExecution.builder()
                        .request(toolExecutionRequest)
                        .result(toolExecutionResult)
                        .build();
                    toolExecutionHandler.accept(toolExecution);  // ← 调用回调
                }
            }
            
            // ← 7. 构建新的 ChatRequest（包含工具执行结果）
            ChatRequest chatRequest = ChatRequest.builder()
                .messages(messagesToSend(memoryId))  // ← 包含历史消息 + 工具结果
                .toolSpecifications(toolSpecifications)
                .build();
            
            // ← 8. 创建新的 Handler（递归调用）
            var handler = new AiServiceStreamingResponseHandler(
                chatExecutor,
                context,
                memoryId,
                partialResponseHandler,
                partialToolExecutionRequestHandler,
                completeToolExecutionRequestHandler,
                toolExecutionHandler,
                completeResponseHandler,
                errorHandler,
                temporaryMemory,
                TokenUsage.sum(tokenUsage, completeResponse.metadata().tokenUsage()),
                toolSpecifications,
                toolExecutors,
                commonGuardrailParams,
                methodKey
            );
            
            // ← 9. 递归调用 LLM（继续 ReAct 循环）
            context.streamingChatModel.chat(chatRequest, handler);
            
        } else {
            // ← 10. 没有工具调用，返回最终结果
            if (completeResponseHandler != null) {
                completeResponseHandler.accept(finalChatResponse);  // ← 调用回调
            }
        }
    }
    
    // ========== 错误处理回调 ==========
    @Override
    public void onError(Throwable error) {
        if (errorHandler != null) {
            try {
                errorHandler.accept(error);  // ← 调用回调
            } catch (Exception e) {
                LOG.error("While handling the following error...", error);
                LOG.error("...the following error happened", e);
            }
        }
    }
}
```

**关键点**：
1. `onPartialResponse` 在每个 token 到达时被调用
2. `onCompleteResponse` 是 ReAct 循环的核心
3. 检测到工具调用后，执行工具，然后**递归创建新的 Handler 继续调用 LLM**
4. 所有回调都是通过 `handler.accept()` 调用的

### 3. 工具注册与执行

**文件**：`com.yupi.yuaicodemother.ai.AiCodeGeneratorServiceFactory`

```java
public AiCodeGeneratorService createAiCodeGeneratorService(long appId, CodeGenTypeEnum codeGenType) {
    return switch (codeGenType) {
        case VUE_PROJECT -> {
            StreamingChatModel streamingChatModel = SpringContextUtil.getBean(
                "streamingChatModelPrototype", StreamingChatModel.class);
            
            yield AiServices.builder(AiCodeGeneratorService.class)
                .chatModel(chatModel)
                .streamingChatModel(streamingChatModel)
                .chatMemoryProvider(memoryId -> chatMemory)
                .tools(toolManager.getAllTools())  // ← 注册所有工具
                .hallucinatedToolNameStrategy(toolExecutionRequest ->
                    ToolExecutionResultMessage.from(toolExecutionRequest,
                        "Error: there is no tool called " + toolExecutionRequest.name())
                )
                .maxSequentialToolsInvocations(20)  // ← 限制递归深度
                .inputGuardrails(new PromptSafetyInputGuardrail())
                .build();
        }
        // ...
    };
}
```

**关键点**：
1. `.tools()` 注册所有可用工具
2. `.maxSequentialToolsInvocations(20)` 防止无限循环
3. `.hallucinatedToolNameStrategy()` 处理 LLM 幻觉（调用不存在的工具）

---

## 完整执行流程

### 流程图

```
用户调用 generateVueProjectCodeStream(appId, message)
    ↓
返回 TokenStream 实例
    ↓
链式调用配置回调
    .onPartialResponse(token -> sink.next(token))
    .onToolExecuted(toolExecution -> log.info(...))
    .onCompleteResponse(response -> buildProject(...))
    .onError(error -> sink.error(error))
    ↓
调用 .start()
    ↓
validateConfiguration()  ← 验证配置合法性
    ↓
构建 ChatRequest（包含消息和工具规范）
    ↓
创建 AiServiceStreamingResponseHandler
    ↓
调用 streamingChatModel.chat(chatRequest, handler)
    ↓
LLM 开始生成响应（异步）
    ↓
┌─────────────────────────────────────────────┐
│         ReAct 循环（可能多次）               │
├─────────────────────────────────────────────┤
│ 1. 每个 token 到达                          │
│    → onPartialResponse 回调被调用            │
│    → token 发送给前端                        │
│                                             │
│ 2. 检测到工具调用                           │
│    → onPartialToolExecutionRequest 回调      │
│    → onCompleteToolExecutionRequest 回调     │
│                                             │
│ 3. 执行工具                                 │
│    → 调用对应的 ToolExecutor                │
│    → 获取执行结果                           │
│    → onToolExecuted 回调被调用               │
│                                             │
│ 4. 将工具结果加入记忆                       │
│    → 构建新的 ChatRequest                   │
│    → 递归调用 LLM（继续 ReAct 循环）        │
│                                             │
│ 5. 重复 1-4，直到 LLM 不再调用工具          │
└─────────────────────────────────────────────┘
    ↓
LLM 生成最终答案
    ↓
onCompleteResponse 回调被调用
    ↓
构建 Vue 项目
    ↓
sink.complete()
    ↓
完成
```

### 代码示例

```java
// 在 AiCodeGeneratorFacade 中
public Flux<String> generateVueProjectCodeStream(long appId, String userMessage) {
    return Flux.create(sink -> {
        try {
            AiCodeGeneratorService service = aiCodeGeneratorServiceFactory
                .getAiCodeGeneratorService(appId, CodeGenTypeEnum.VUE_PROJECT);
            
            TokenStream tokenStream = service.generateVueProjectCodeStream(appId, userMessage);
            
            // 配置回调
            tokenStream
                // ← 1. 流式输出 token
                .onPartialResponse(chunk -> {
                    log.info("📤 发送 token: {}", chunk);
                    sink.next(chunk);
                })
                
                // ← 2. 工具执行回调
                .onToolExecuted(toolExecution -> {
                    log.info("🔧 工具执行完成: {}", toolExecution.request().name());
                    log.info("📊 执行结果: {}", toolExecution.result());
                })
                
                // ← 3. 完成响应回调
                .onCompleteResponse(response -> {
                    log.info("✅ 响应完成，开始构建 Vue 项目");
                    
                    // 构建 Vue 项目
                    String projectPath = "tmp/code_output/vue_project_" + appId;
                    vueProjectBuilder.buildProject(projectPath);
                    
                    sink.complete();
                })
                
                // ← 4. 错误处理回调
                .onError(error -> {
                    log.error("❌ AI 调用失败", error);
                    sink.error(error);
                })
                
                // ← 5. 启动流式调用
                .start();
                
        } catch (Exception e) {
            sink.error(e);
        }
    });
}
```

---

## 实战应用

### 1. 基础使用

```java
TokenStream tokenStream = aiService.generateCode(userMessage);

tokenStream
    .onPartialResponse(token -> System.out.println(token))
    .onCompleteResponse(response -> System.out.println("完成"))
    .onError(error -> System.err.println("错误: " + error))
    .start();
```

### 2. 流式输出到前端

```java
return Flux.create(sink -> {
    tokenStream
        .onPartialResponse(chunk -> sink.next(chunk))
        .onCompleteResponse(response -> sink.complete())
        .onError(sink::error)
        .start();
});
```

### 3. 监控工具执行

```java
tokenStream
    .onPartialResponse(token -> sink.next(token))
    .onToolExecuted(toolExecution -> {
        log.info("工具: {}", toolExecution.request().name());
        log.info("参数: {}", toolExecution.request().arguments());
        log.info("结果: {}", toolExecution.result());
    })
    .onCompleteResponse(response -> sink.complete())
    .onError(sink::error)
    .start();
```

### 4. 处理多个工具调用

```java
// ReAct 循环会自动处理多个工具调用
// 例如：用户要求"创建文件并读取"
// 框架会自动：
// 1. 调用 writeFile 工具
// 2. 获取结果
// 3. 继续调用 readFile 工具
// 4. 获取结果
// 5. LLM 生成最终答案

tokenStream
    .onPartialResponse(token -> sink.next(token))
    .onToolExecuted(toolExecution -> {
        log.info("执行工具: {}", toolExecution.request().name());
    })
    .onCompleteResponse(response -> {
        log.info("所有工具执行完成，LLM 生成了最终答案");
    })
    .onError(sink::error)
    .start();
```

### 5. 自定义错误处理

```java
tokenStream
    .onPartialResponse(token -> sink.next(token))
    .onCompleteResponse(response -> sink.complete())
    .onError(error -> {
        if (error instanceof TimeoutException) {
            log.error("请求超时");
        } else if (error instanceof IllegalArgumentException) {
            log.error("参数错误");
        } else {
            log.error("未知错误", error);
        }
        sink.error(error);
    })
    .start();
```

---

## 总结

### ReAct 模式的核心

1. **循环结构**：通过递归创建 Handler 实现 ReAct 循环
2. **工具集成**：自动检测和执行工具调用
3. **记忆管理**：每次对话和工具结果都加入 ChatMemory
4. **流式处理**：支持 token-by-token 输出

### 回调机制的核心

1. **异步非阻塞**：不需要等待 LLM 完成
2. **多阶段处理**：可以在不同阶段做不同的事
3. **链式调用**：支持流畅的 API 设计
4. **配置验证**：确保必需的回调都已设置

### 关键源码文件

| 文件 | 职责 |
|------|------|
| `AiServiceTokenStream` | 回调配置器 |
| `AiServiceStreamingResponseHandler` | ReAct 循环核心 |
| `ToolExecutor` | 工具执行器 |
| `ChatMemory` | 对话记忆管理 |
| `AiCodeGeneratorServiceFactory` | AI 服务工厂 |

### 学习建议

1. **理解回调**：回调是异步编程的基础，理解它对学习 ReAct 很重要
2. **追踪流程**：从 `start()` 开始，追踪代码执行流程
3. **调试工具**：添加日志，观察各个回调的执行顺序
4. **实践应用**：修改回调函数，看看不同的处理方式

---

## 参考资源

- LangChain4J 官方文档：https://docs.langchain4j.dev
- ReAct 论文：https://arxiv.org/abs/2210.03629
- 项目代码：`D:\IDEA Projects\langchain4JLearning\yu-ai-code-mother`
