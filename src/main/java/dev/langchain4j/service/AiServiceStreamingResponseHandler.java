package dev.langchain4j.service;

import dev.langchain4j.Internal;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.guardrail.ChatExecutor;
import dev.langchain4j.guardrail.GuardrailRequestParams;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.tool.ToolExecution;
import dev.langchain4j.service.tool.ToolExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static dev.langchain4j.internal.Utils.copy;
import static dev.langchain4j.internal.ValidationUtils.ensureNotNull;

/**
 * 处理来自AI服务的语言模型的流式响应。
 * 
 * <p><b>职责：</b>
 * <ul>
 *   <li>处理来自LLM的逐令牌流式响应</li>
 *   <li>实现工具执行的ReAct（推理+行动）循环</li>
 *   <li>管理对话内存和令牌使用跟踪</li>
 *   <li>与护栏集成进行输入/输出验证</li>
 *   <li>处理文本响应和工具执行请求</li>
 * </ul>
 * 
 * <p><b>ReAct循环实现：</b>
 * 核心ReAct循环在 {@link #onCompleteResponse(ChatResponse)} 中实现：
 * <ol>
 *   <li>从LLM接收完整响应</li>
 *   <li>检查响应是否包含工具执行请求</li>
 *   <li>如果是：执行工具，将结果添加到内存，递归调用LLM</li>
 *   <li>如果否：调用完整响应处理器并完成</li>
 * </ol>
 * 
 * <p><b>线程安全性：</b> 不是线程安全的。回调可能从不同线程调用，
 * 但处理器本身不应在线程间共享。
 * 
 * @see TokenStream
 * @see AiServiceTokenStream
 */
@Internal
class AiServiceStreamingResponseHandler implements StreamingChatResponseHandler {
    private static final Logger LOG = LoggerFactory.getLogger(AiServiceStreamingResponseHandler.class);

    // ==================== Configuration ====================
    
    /** 用于在聊天请求上运行护栏的执行器 */
    private final ChatExecutor chatExecutor;
    
    /** 包含流式聊天模型和服务的上下文 */
    private final AiServiceContext context;
    
    /** 用于存储对话历史的 ID */
    private final Object memoryId;
    
    /** 验证用的通用护栏参数 */
    private final GuardrailRequestParams commonGuardrailParams;
    
    /** 用于标识 AI 服务方法的键 */
    private final Object methodKey;

    // ==================== Callback Handlers ====================
    
    /** 部分响应令牌的处理器 */
    private final Consumer<String> partialResponseHandler;
    
    /** 部分工具执行请求的处理器（流式） */
    private final BiConsumer<Integer, ToolExecutionRequest> partialToolExecutionRequestHandler;
    
    /** 完整工具执行请求的处理器 */
    private final BiConsumer<Integer, ToolExecutionRequest> completeToolExecutionRequestHandler;
    
    /** 工具执行后调用的处理器 */
    private final Consumer<ToolExecution> toolExecutionHandler;
    
    /** 当完整响应准备好时调用的处理器 */
    private final Consumer<ChatResponse> completeResponseHandler;

    /** 流式传输期间错误的处理器 */
    private final Consumer<Throwable> errorHandler;

    // ==================== State Management ====================
    
    /** 在此会话期间存储消息的临时内存 */
    private final ChatMemory temporaryMemory;
    
    /** 在 ReAct 循环迭代中累积令牌使用量 */
    private final TokenUsage tokenUsage;

    /** 模型可以请求执行的可用工具 */
    private final List<ToolSpecification> toolSpecifications;
    
    /** 工具名称到其执行器的映射 */
    private final Map<String, ToolExecutor> toolExecutors;
    
    /** 启用输出护栏时的部分响应缓冲区 */
    private final List<String> responseBuffer = new ArrayList<>();
    
    /** 指示是否配置了输出护栏的标志 */
    private final boolean hasOutputGuardrails;

    AiServiceStreamingResponseHandler(
            ChatExecutor chatExecutor,
            AiServiceContext context,
            Object memoryId,
            Consumer<String> partialResponseHandler,
            BiConsumer<Integer, ToolExecutionRequest> partialToolExecutionRequestHandler,
            BiConsumer<Integer, ToolExecutionRequest> completeToolExecutionRequestHandler,
            Consumer<ToolExecution> toolExecutionHandler,
            Consumer<ChatResponse> completeResponseHandler,
            Consumer<Throwable> errorHandler,
            ChatMemory temporaryMemory,
            TokenUsage tokenUsage,
            List<ToolSpecification> toolSpecifications,
            Map<String, ToolExecutor> toolExecutors,
            GuardrailRequestParams commonGuardrailParams,
            Object methodKey) {
        this.chatExecutor = ensureNotNull(chatExecutor, "chatExecutor");
        this.context = ensureNotNull(context, "context");
        this.memoryId = ensureNotNull(memoryId, "memoryId");
        this.methodKey = methodKey;

        this.partialResponseHandler = ensureNotNull(partialResponseHandler, "partialResponseHandler");
        this.partialToolExecutionRequestHandler = partialToolExecutionRequestHandler;
        this.completeToolExecutionRequestHandler = completeToolExecutionRequestHandler;
        this.completeResponseHandler = completeResponseHandler;
        this.toolExecutionHandler = toolExecutionHandler;
        this.errorHandler = errorHandler;

        this.temporaryMemory = temporaryMemory;
        this.tokenUsage = ensureNotNull(tokenUsage, "tokenUsage");
        this.commonGuardrailParams = commonGuardrailParams;

        this.toolSpecifications = copy(toolSpecifications);
        this.toolExecutors = copy(toolExecutors);
        this.hasOutputGuardrails = context.guardrailService().hasOutputGuardrails(methodKey);
    }
    /**
     * 当来自语言模型的部分响应令牌到达时调用。
     * 
     * <p><b>缓冲行为：</b> 如果启用了输出护栏，部分响应将被缓冲
     * 直到护栏验证完成。否则，它们会立即传递给处理器。
     * 
     * @param partialResponse 来自模型的单个令牌或部分文本
     */
    @Override
    public void onPartialResponse(String partialResponse) {
        // If we're using output guardrails, then buffer the partial response until the guardrails have completed
        if (hasOutputGuardrails) {
            responseBuffer.add(partialResponse);
        } else {
            partialResponseHandler.accept(partialResponse);
        }
    }

    /**
     * 在流式传输期间接收到部分工具执行请求时调用。
     * 
     * <p><b>执行顺序：</b> 一旦部分工具信息可用，就立即调用，
     * 在工具执行请求完成之前。
     * 
     * @param index 工具执行请求的索引
     * @param partialToolExecutionRequest 正在流式传输的部分工具执行请求
     */
    @Override
    public void onPartialToolExecutionRequest(int index, ToolExecutionRequest partialToolExecutionRequest) {
        // If we're using output guardrails, then buffer the partial response until the guardrails have completed
        if (partialToolExecutionRequestHandler != null) {
            partialToolExecutionRequestHandler.accept(index, partialToolExecutionRequest);
        }
    }

    /**
     * 当语言模型完成流式传输完整响应时调用。
     * 
     * <p><b>核心 ReAct 循环实现：</b> 此方法实现了 ReAct 模式的核心：
     * <ol>
     *   <li><b>将响应添加到内存：</b> 将 AI 的响应存储在聊天内存中</li>
     *   <li><b>检查工具请求：</b> 检查响应是否包含工具执行请求</li>
     *   <li><b>如果请求了工具：</b>
     *     <ul>
     *       <li>按顺序执行每个工具</li>
     *       <li>将工具结果存储在内存中</li>
     *       <li>调用工具执行处理器</li>
     *       <li>使用更新的上下文递归调用模型（ReAct 循环迭代）</li>
     *     </ul>
     *   </li>
     *   <li><b>如果没有工具：</b>
     *     <ul>
     *       <li>如果配置了输出护栏，则应用</li>
     *       <li>调用完整响应处理器</li>
     *       <li>完成流式传输</li>
     *     </ul>
     *   </li>
     * </ol>
     * 
     * <p><b>令牌使用跟踪：</b> 在所有 ReAct 循环迭代中累积令牌使用量。
     * 
     * <p><b>护栏集成：</b> 在调用完整响应处理器之前，将输出护栏应用于最终响应。
     * 
     * @param completeResponse 来自语言模型的完整响应
     */
    @Override
    public void onCompleteResponse(ChatResponse completeResponse) {
        AiMessage aiMessage = completeResponse.aiMessage();
        
        // Store the AI's response in memory for context in subsequent iterations
        addToMemory(aiMessage);
        
        // Check if the model requested tool execution (ReAct pattern)
        if (aiMessage.hasToolExecutionRequests()) {
            // Execute each tool sequentially
            for (ToolExecutionRequest toolExecutionRequest : aiMessage.toolExecutionRequests()) {
                String toolName = toolExecutionRequest.name();
                ToolExecutor toolExecutor = toolExecutors.get(toolName);
                
                // Execute the tool and get the result
                String toolExecutionResult = toolExecutor.execute(toolExecutionRequest, memoryId);
                
                // Create a message containing the tool result and add to memory
                ToolExecutionResultMessage toolExecutionResultMessage =
                        ToolExecutionResultMessage.from(toolExecutionRequest, toolExecutionResult);
                addToMemory(toolExecutionResultMessage);
                
                // Invoke the tool execution callback
                if (toolExecutionHandler != null) {
                    ToolExecution toolExecution = ToolExecution.builder()
                            .request(toolExecutionRequest)
                            .result(toolExecutionResult)
                            .build();
                    toolExecutionHandler.accept(toolExecution);
                }
            }
            
            // Build a new chat request with the updated memory (including tool results)
            ChatRequest chatRequest = ChatRequest.builder()
                    .messages(messagesToSend(memoryId))
                    .toolSpecifications(toolSpecifications)
                    .build();
            
            // Recursively create a new handler for the next ReAct iteration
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
                    methodKey);
            
            // Send the new request to the model with the updated context
            context.streamingChatModel.chat(chatRequest, handler);
        } else {
            // No tool execution requested - this is the final response
            if (completeResponseHandler != null) {
                // Build the final response with accumulated token usage
                ChatResponse finalChatResponse = ChatResponse.builder()
                        .aiMessage(aiMessage)
                        .metadata(completeResponse.metadata().toBuilder()
                                .tokenUsage(tokenUsage.add(
                                        completeResponse.metadata().tokenUsage()))
                                .build())
                        .build();

                // Apply output guardrails if configured
                if (hasOutputGuardrails) {
                    if (commonGuardrailParams != null) {
                        var newCommonParams = GuardrailRequestParams.builder()
                                .chatMemory(getMemory())
                                .augmentationResult(commonGuardrailParams.augmentationResult())
                                .userMessageTemplate(commonGuardrailParams.userMessageTemplate())
                                .variables(commonGuardrailParams.variables())
                                .build();

                        var outputGuardrailParams = OutputGuardrailRequest.builder()
                                .responseFromLLM(finalChatResponse)
                                .chatExecutor(chatExecutor)
                                .requestParams(newCommonParams)
                                .build();

                        finalChatResponse =
                                context.guardrailService().executeGuardrails(methodKey, outputGuardrailParams);
                    }

                    // Process buffered partial responses after guardrails validation
                    responseBuffer.forEach(partialResponseHandler::accept);
                    responseBuffer.clear();
                }

                // Invoke the complete response handler with the final response
                completeResponseHandler.accept(finalChatResponse);
            }
        }
    }

    /**
     * 检索当前会话的聊天内存。
     * 
     * <p>使用配置的内存 ID 来获取或创建持久化内存（如果可用），
     * 否则使用此会话的临时内存。
     * 
     * @return 此会话的聊天内存
     */
    private ChatMemory getMemory() {
        return getMemory(memoryId);
    }

    /**
     * 检索特定内存 ID 的聊天内存。
     * 
     * <p><b>行为：</b>
     * <ul>
     *   <li>如果 AI 服务配置了持久化聊天内存，则检索或创建它</li>
     *   <li>否则，使用此流式会话的临时内存</li>
     * </ul>
     * 
     * @param memId 要检索的内存 ID
     * @return 与给定 ID 关联的聊天内存
     */
    private ChatMemory getMemory(Object memId) {
        return context.hasChatMemory() ? context.chatMemoryService.getOrCreateChatMemory(memoryId) : temporaryMemory;
    }

    /**
     * 将聊天消息添加到当前会话的内存中。
     * 
     * <p>这用于在 ReAct 循环期间存储 AI 响应和工具执行结果。
     * 
     * @param chatMessage 要添加到内存的消息
     */
    private void addToMemory(ChatMessage chatMessage) {
        getMemory().add(chatMessage);
    }

    /**
     * 从特定内存 ID 的聊天内存中检索所有消息。
     * 
     * <p>用于通过包含所有先前的消息（用户消息、AI 响应和工具结果）
     * 来为下一个 ReAct 迭代构建上下文。
     * 
     * @param memoryId 要从中检索消息的内存 ID
     * @return 内存中存储的所有消息
     */
    private List<ChatMessage> messagesToSend(Object memoryId) {
        return getMemory(memoryId).messages();
    }

    /**
     * 当流式传输期间发生错误时调用。
     * 
     * <p><b>错误处理：</b>
     * <ul>
     *   <li>如果注册了错误处理器，使用错误调用它</li>
     *   <li>如果错误处理器本身抛出异常，记录两个错误</li>
     *   <li>如果没有注册错误处理器，以 WARN 级别记录错误</li>
     * </ul>
     * 
     * @param error 流式传输期间发生的错误
     */
    @Override
    public void onError(Throwable error) {
        if (errorHandler != null) {
            try {
                errorHandler.accept(error);
            } catch (Exception e) {
                LOG.error("While handling the following error...", error);
                LOG.error("...the following error happened", e);
            }
        } else {
            LOG.warn("Ignored error", error);
        }
    }
}
