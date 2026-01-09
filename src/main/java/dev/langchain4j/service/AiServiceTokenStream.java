package dev.langchain4j.service;

import dev.langchain4j.Internal;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.guardrail.ChatExecutor;
import dev.langchain4j.guardrail.GuardrailRequestParams;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.service.tool.ToolExecution;
import dev.langchain4j.service.tool.ToolExecutor;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static dev.langchain4j.internal.Utils.copy;
import static dev.langchain4j.internal.ValidationUtils.ensureNotEmpty;
import static dev.langchain4j.internal.ValidationUtils.ensureNotNull;

/**
 * {@link TokenStream} 的实现，处理来自语言模型的流式响应，
 * 支持工具执行（ReAct模式）、RAG内容检索和护栏。
 * 
 * <p><b>架构：</b>
 * <ul>
 *   <li>管理流式生命周期和回调注册</li>
 *   <li>将实际流式处理委托给 {@link AiServiceStreamingResponseHandler}</li>
 *   <li>实现工具执行的ReAct（推理+行动）循环</li>
 *   <li>与护栏集成进行输入/输出验证</li>
 * </ul>
 * 
 * <p><b>线程安全性：</b> 不是线程安全的。应该在单个请求上下文中创建和使用。
 * 
 * @see TokenStream
 * @see AiServiceStreamingResponseHandler
 */
@Internal
public class AiServiceTokenStream implements TokenStream {
    
    // ==================== 初始化参数 ====================
    // 这些字段在构造时设置并保持不可变
    
    /** 要发送给语言模型的聊天消息 */
    private final List<ChatMessage> messages;
    
    /** 模型可以请求执行的可用工具规范 */
    private final List<ToolSpecification> toolSpecifications;
    
    /** 工具名称到其执行器的映射，用于ReAct循环 */
    private final Map<String, ToolExecutor> toolExecutors;
    
    /** 从RAG系统检索的内容（如果适用） */
    private final List<Content> retrievedContents;
    
    /** 包含流式聊天模型和其他服务的上下文 */
    private final AiServiceContext context;
    
    /** 用于存储对话历史的内存ID */
    private final Object memoryId;
    
    /** 用于输入/输出验证的通用护栏参数 */
    private final GuardrailRequestParams commonGuardrailParams;
    
    /** 用于标识正在调用的AI服务方法的方法键 */
    private final Object methodKey;
    
    // ==================== 回调处理器 ====================
    // 这些通过构建器模式方法注册并在流式期间使用

    // Consumer<?> 的含义是当前这个属性能够处理 <?> 类型的数据但是不会有返回值(相当于回调,将对应的函数交给框架进行管理)
    /** 为每个部分响应令牌调用的处理器 */
    private Consumer<String> partialResponseHandler;
    
    /** 当检索到RAG内容时调用的处理器 */
    private Consumer<List<Content>> contentsHandler;
    
    /** 工具执行后调用的处理器 */
    private Consumer<ToolExecution> toolExecutionHandler;
    
    /** 接收到完整响应时调用的处理器 */
    private Consumer<ChatResponse> completeResponseHandler;
    
    /** 流式期间发生错误时调用的处理器 */
    private Consumer<Throwable> errorHandler;
    
    /** 为部分工具执行请求（流式）调用的处理器 */
    private BiConsumer<Integer, ToolExecutionRequest> partialToolExecutionRequestHandler;
    
    /** 为完整工具执行请求调用的处理器 */
    private BiConsumer<Integer, ToolExecutionRequest> completeToolExecutionRequestHandler;
    
    // ==================== 回调调用计数器 ====================
    // 用于验证确保回调注册了恰好所需的次数
    
    /** onPartialResponse调用计数器（必须恰好为1） */
    private int onPartialResponseInvoked;
    
    /** onCompleteResponse调用计数器（必须为0或1） */
    private int onCompleteResponseInvoked;
    
    /** onRetrieved调用计数器（必须为0或1） */
    private int onRetrievedInvoked;
    
    /** onToolExecuted调用计数器（必须为0或1） */
    private int onToolExecutedInvoked;
    
    /** onError调用计数器（必须为0或1） */
    private int onErrorInvoked;
    
    /** ignoreErrors调用计数器（必须为0或1） */
    private int ignoreErrorsInvoked;

    /**
     * 使用给定参数创建 {@link AiServiceTokenStream} 的新实例。
     * 
     * <p><b>初始化：</b> 此构造函数执行所有必需参数的验证和初始化。
     * 它不会启动流式；使用 {@link #start()} 来开始。
     *
     * @param parameters 创建令牌流的参数，不能为null
     * @throws IllegalArgumentException 如果缺少必需参数或参数无效
     */
    public AiServiceTokenStream(AiServiceTokenStreamParameters parameters) {
        ensureNotNull(parameters, "parameters");
        this.messages = copy(ensureNotEmpty(parameters.messages(), "messages"));
        this.toolSpecifications = copy(parameters.toolSpecifications());
        this.toolExecutors = copy(parameters.toolExecutors());
        this.retrievedContents = copy(parameters.gretrievedContents());
        this.context = ensureNotNull(parameters.context(), "context");
        ensureNotNull(this.context.streamingChatModel, "streamingChatModel");
        this.memoryId = ensureNotNull(parameters.memoryId(), "memoryId");
        this.commonGuardrailParams = parameters.commonGuardrailParams();
        this.methodKey = parameters.methodKey();
    }

    /**
     * 为部分响应令牌注册处理器。
     * 
     * <p><b>要求：</b> 在调用 {@link #start()} 之前必须恰好调用此方法一次。
     * 
     * @param partialResponseHandler 为每个令牌调用的处理器，不能为 null
     * @return 此流用于方法链式调用
     */
    @Override
    public TokenStream onPartialResponse(Consumer<String> partialResponseHandler) {
        this.partialResponseHandler = partialResponseHandler;
        this.onPartialResponseInvoked++;
        return this;
    }

    /**
     * 为部分工具执行请求注册处理器。
     * 
     * <p><b>可选：</b> 此方法是可选的，可以调用 0 或 1 次。
     * 
     * @param toolExecutionRequestHandler 当工具请求流式传输时调用的处理器，可以为 null
     * @return 此流用于方法链式调用
     */
    @Override
    public TokenStream onPartialToolExecutionRequest(BiConsumer<Integer, ToolExecutionRequest> toolExecutionRequestHandler) {
        this.partialToolExecutionRequestHandler = toolExecutionRequestHandler;
        return this;
    }

    /**
     * 为完整工具执行请求注册处理器。
     * 
     * <p><b>可选：</b> 此方法是可选的，可以调用 0 或 1 次。
     * 
     * @param completedHandler 当工具请求完成时调用的处理器，可以为 null
     * @return 此流用于方法链式调用
     */
    @Override
    public TokenStream onCompleteToolExecutionRequest(BiConsumer<Integer, ToolExecutionRequest> completedHandler) {
        this.completeToolExecutionRequestHandler = completedHandler;
        return this;
    }

    /**
     * 为 RAG 检索的内容注册处理器。
     * 
     * <p><b>可选：</b> 此方法是可选的，可以调用 0 或 1 次。
     * 
     * <p><b>执行顺序：</b> 此处理器在调用 LLM 之前被调用。
     * 
     * @param contentsHandler 使用检索内容调用的处理器，可以为 null
     * @return 此流用于方法链式调用
     */
    @Override
    public TokenStream onRetrieved(Consumer<List<Content>> contentsHandler) {
        this.contentsHandler = contentsHandler;
        this.onRetrievedInvoked++;
        return this;
    }

    /**
     * 为工具执行事件注册处理器。
     * 
     * <p><b>可选：</b> 此方法是可选的，可以调用 0 或 1 次。
     * 
     * <p><b>执行顺序：</b> 此处理器在 ReAct 循环中每个工具执行后调用。
     * 
     * @param toolExecutionHandler 工具执行后调用的处理器，可以为 null
     * @return 此流用于方法链式调用
     */
    @Override
    public TokenStream onToolExecuted(Consumer<ToolExecution> toolExecutionHandler) {
        this.toolExecutionHandler = toolExecutionHandler;
        this.onToolExecutedInvoked++;
        return this;
    }

    /**
     * 为完整响应注册处理器。
     * 
     * <p><b>可选：</b> 此方法是可选的，可以调用 0 或 1 次。
     * 
     * <p><b>执行顺序：</b> 此处理器在所有流式传输完成后调用。
     * 
     * @param completionHandler 使用完整响应调用的处理器，可以为 null
     * @return 此流用于方法链式调用
     */
    @Override
    public TokenStream onCompleteResponse(Consumer<ChatResponse> completionHandler) {
        this.completeResponseHandler = completionHandler;
        this.onCompleteResponseInvoked++;
        return this;
    }

    /**
     * 为流式传输期间的错误注册处理器。
     * 
     * <p><b>要求：</b> 必须恰好调用此方法或 {@link #ignoreErrors()} 一次。
     * 
     * @param errorHandler 发生错误时调用的处理器，不能为 null
     * @return 此流用于方法链式调用
     */
    @Override
    public TokenStream onError(Consumer<Throwable> errorHandler) {
        this.errorHandler = errorHandler;
        this.onErrorInvoked++;
        return this;
    }

    /**
     * 在流式传输期间抑制错误处理。
     * 
     * <p><b>要求：</b> 必须恰好调用此方法或 {@link #onError(Consumer)} 一次。
     * 
     * <p><b>行为：</b> 错误将以 WARN 级别记录，但不会传递给任何处理器。
     * 
     * @return 此流用于方法链式调用
     */
    @Override
    public TokenStream ignoreErrors() {
        this.errorHandler = null;
        this.ignoreErrorsInvoked++;
        return this;
    }

    /**
     * 启动流式传输过程。
     * 
     * <p><b>执行流程：</b>
     * <ol>
     *   <li>验证所有必需的回调是否已注册</li>
     *   <li>如果检索到内容，调用 RAG 内容处理器</li>
     *   <li>创建带有护栏支持的 {@link ChatExecutor}</li>
     *   <li>创建 {@link AiServiceStreamingResponseHandler} 来管理 ReAct 循环</li>
     *   <li>异步地将聊天请求发送给流式模型</li>
     * </ol>
     * 
     * <p><b>ReAct 循环：</b> 实际的 ReAct（推理+行动）循环在
     * {@link AiServiceStreamingResponseHandler#onCompleteResponse(ChatResponse)} 中实现，它处理
     * 工具执行请求并递归调用模型，直到不再需要工具。
     * 
     * <p><b>线程安全：</b> 此方法是异步的。在流式传输过程中，回调可能从
     * 不同线程调用。
     * 
     * @throws IllegalConfigurationException 如果配置验证失败
     */
    @Override
    public void start() {
        validateConfiguration();
        // 创建message
        ChatRequest chatRequest = ChatRequest.builder()
                .messages(messages)
                .toolSpecifications(toolSpecifications)
                .build();
        // 护轨是在这个部分被引入的
        // Create guardrail executor for input/output validation
        ChatExecutor chatExecutor = ChatExecutor.builder(context.streamingChatModel)
                .errorHandler(errorHandler)
                .chatRequest(chatRequest)
                .build();
        
        // Create response handler that implements the ReAct loop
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
                initTemporaryMemory(context, messages),
                new TokenUsage(),
                toolSpecifications,
                toolExecutors,
                commonGuardrailParams,
                methodKey);
        
        // Handle RAG retrieved content before calling the model
        if (contentsHandler != null && retrievedContents != null) {
            contentsHandler.accept(retrievedContents);
        }
        
        // Send request to LLM asynchronously
        context.streamingChatModel.chat(chatRequest, handler);
    }

    /**
     * 验证所有必需的回调是否恰好注册了所需的次数。
     * 
     * <p><b>验证规则：</b>
     * <ul>
     *   <li>{@code onPartialResponse} 必须恰好调用 1 次</li>
     *   <li>{@code onCompleteResponse} 最多调用 1 次</li>
     *   <li>{@code onRetrieved} 最多调用 1 次</li>
     *   <li>{@code onToolExecuted} 最多调用 1 次</li>
     *   <li>{@code onError} 或 {@code ignoreErrors} 必须恰好调用 1 次</li>
     * </ul>
     * 
     * @throws IllegalConfigurationException 如果违反任何验证规则
     */
    private void validateConfiguration() {
        if (onPartialResponseInvoked != 1) {
            throw new IllegalConfigurationException("onPartialResponse must be invoked on TokenStream exactly 1 time");
        }
        if (onCompleteResponseInvoked > 1) {
            throw new IllegalConfigurationException("onCompleteResponse can be invoked on TokenStream at most 1 time");
        }
        if (onRetrievedInvoked > 1) {
            throw new IllegalConfigurationException("onRetrieved can be invoked on TokenStream at most 1 time");
        }
        if (onToolExecutedInvoked > 1) {
            throw new IllegalConfigurationException("onToolExecuted can be invoked on TokenStream at most 1 time");
        }
        if (onErrorInvoked + ignoreErrorsInvoked != 1) {
            throw new IllegalConfigurationException(
                    "One of [onError, ignoreErrors] " + "must be invoked on TokenStream exactly 1 time");
        }
    }

    /**
     * 为此流式会话初始化临时聊天内存。
     * 
     * <p><b>目的：</b> 在流式会话期间存储消息。如果 AI 服务
     * 配置了持久化聊天内存，将使用该内存。
     * 
     * <p><b>容量：</b> 使用 {@link Integer#MAX_VALUE} 作为窗口大小，
     * 实际上存储此会话中的所有消息。
     * 
     * @param context 包含聊天内存配置的 AI 服务上下文
     * @param messagesToSend 要添加到内存的初始消息
     * @return 此会话的新 {@link ChatMemory} 实例
     */
    private ChatMemory initTemporaryMemory(AiServiceContext context, List<ChatMessage> messagesToSend) {
        var chatMemory = MessageWindowChatMemory.withMaxMessages(Integer.MAX_VALUE);

        if (!context.hasChatMemory()) {
            chatMemory.add(messagesToSend);
        }

        return chatMemory;
    }
}
