package dev.langchain4j.model.openai;

import dev.langchain4j.Internal;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.internal.chat.*;
import dev.langchain4j.model.openai.internal.completion.CompletionChoice;
import dev.langchain4j.model.openai.internal.completion.CompletionResponse;
import dev.langchain4j.model.openai.internal.shared.Usage;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import static dev.langchain4j.internal.Utils.isNullOrBlank;
import static dev.langchain4j.internal.Utils.isNullOrEmpty;
import static dev.langchain4j.model.openai.internal.OpenAiUtils.finishReasonFrom;
import static dev.langchain4j.model.openai.internal.OpenAiUtils.tokenUsageFrom;
import static java.util.Collections.singletonList;
import static java.util.stream.Collectors.toList;

/**
 * 从OpenAI流式API响应构建完整的ChatResponse对象。
 * 
 * <p><b>线程安全性：</b> 这个类必须是线程安全的，因为流式响应可能在不同的线程上到达，
 * 而不是发起请求的线程。使用AtomicReference和ConcurrentHashMap确保线程安全的更新。
 * 
 * <p><b>流式聚合：</b> 聚合来自OpenAI流式API的部分响应：
 * <ul>
 *   <li>文本内容令牌被连接成完整的响应</li>
 *   <li>工具执行请求及其参数被累积</li>
 *   <li>元数据（id、model、token使用量）从流式块中捕获</li>
 * </ul>
 * 
 * <p><b>使用方式：</b>
 * <ol>
 *   <li>创建新实例</li>
 *   <li>为每个流式块调用 {@link #append(ChatCompletionResponse)}</li>
 *   <li>调用 {@link #build()} 获取最终的 {@link ChatResponse}</li>
 * </ol>
 * 
 * @see OpenAiStreamingChatModel
 */
@Internal
public class OpenAiStreamingResponseBuilder {

    // ==================== 文本内容 ====================
    
    /** 累积来自流式响应的文本内容令牌 */
    private final StringBuffer contentBuilder = new StringBuffer();

    // ==================== 旧版工具支持 ====================
    // 这些字段支持已弃用的function_call格式
    
    /** 从旧版function_call格式累积工具名称 */
    private final StringBuffer toolNameBuilder = new StringBuffer();
    
    /** 从旧版function_call格式累积工具参数 */
    private final StringBuffer toolArgumentsBuilder = new StringBuffer();

    // ==================== 工具执行请求 ====================
    // 将工具索引映射到其构建器，用于处理多个并行工具调用
    
    /** 将工具索引映射到其执行请求构建器，用于并行工具调用 */
    private final Map<Integer, ToolExecutionRequestBuilder> indexToToolExecutionRequestBuilder = new ConcurrentHashMap<>();

    // ==================== 响应元数据 ====================
    
    /** 此API响应的唯一标识符 */
    private final AtomicReference<String> id = new AtomicReference<>();
    
    /** 响应创建时的Unix时间戳 */
    private final AtomicReference<Long> created = new AtomicReference<>();
    
    /** 生成响应的模型名称 */
    private final AtomicReference<String> model = new AtomicReference<>();
    
    /** 用于此请求的服务层级（例如："default"） */
    private final AtomicReference<String> serviceTier = new AtomicReference<>();
    
    /** 用于可重现性的系统指纹 */
    private final AtomicReference<String> systemFingerprint = new AtomicReference<>();
    
    /** Token使用量（prompt、completion、total） */
    private final AtomicReference<TokenUsage> tokenUsage = new AtomicReference<>();
    
    /** 模型停止生成的原因 */
    private final AtomicReference<FinishReason> finishReason = new AtomicReference<>();

    /**
     * 将部分流式响应添加到构建器中。
     * 
     * <p><b>处理流程：</b>
     * <ol>
     *   <li>提取并更新响应元数据（id、model、token使用量等）</li>
     *   <li>处理文本内容令牌，累积到contentBuilder中</li>
     *   <li>处理旧版function_call格式的工具调用</li>
     *   <li>处理新版tool_calls格式的工具调用（支持并行调用）</li>
     * </ol>
     * 
     * <p><b>线程安全：</b> 所有更新操作都是线程安全的，使用AtomicReference和ConcurrentHashMap。
     * 
     * @param partialResponse 来自OpenAI API的部分流式响应
     */
    public void append(ChatCompletionResponse partialResponse) {
        if (partialResponse == null) {
            return;
        }

        // 更新响应元数据（只设置一次，后续调用不会覆盖）
        if (!isNullOrBlank(partialResponse.id())) {
            this.id.set(partialResponse.id());
        }
        if (partialResponse.created() != null) {
            this.created.set(partialResponse.created());
        }
        if (!isNullOrBlank(partialResponse.model())) {
            this.model.set(partialResponse.model());
        }
        if (!isNullOrBlank(partialResponse.serviceTier())) {
            this.serviceTier.set(partialResponse.serviceTier());
        }
        if (!isNullOrBlank(partialResponse.systemFingerprint())) {
            this.systemFingerprint.set(partialResponse.systemFingerprint());
        }

        // 更新token使用量
        Usage usage = partialResponse.usage();
        if (usage != null) {
            this.tokenUsage.set(tokenUsageFrom(usage));
        }

        // 处理选择项（通常只有一个）
        List<ChatCompletionChoice> choices = partialResponse.choices();
        if (choices == null || choices.isEmpty()) {
            return;
        }

        ChatCompletionChoice chatCompletionChoice = choices.get(0);
        if (chatCompletionChoice == null) {
            return;
        }

        // 设置完成原因
        String finishReason = chatCompletionChoice.finishReason();
        if (finishReason != null) {
            this.finishReason.set(finishReasonFrom(finishReason));
        }

        // 处理增量内容（实际的数据部分）
        Delta delta = chatCompletionChoice.delta();
        if (delta == null) {
            return;
        }

        // 累积文本内容令牌
        String content = delta.content();
        if (!isNullOrEmpty(content)) {
            this.contentBuilder.append(content);
        }

        // 处理旧版function_call格式（已弃用但保留兼容性）
        if (delta.functionCall() != null) {
            FunctionCall functionCall = delta.functionCall();

            if (functionCall.name() != null) {
                this.toolNameBuilder.append(functionCall.name());
            }

            if (functionCall.arguments() != null) {
                this.toolArgumentsBuilder.append(functionCall.arguments());
            }
        }

        // 处理新版tool_calls格式（支持并行工具调用）
        if (delta.toolCalls() != null) {
            // TODO: 移除调试输出
            System.out.println("OLOLO " + delta.toolCalls());

            for (ToolCall toolCall : delta.toolCalls()) {
                // 获取或创建对应索引的工具构建器
                ToolExecutionRequestBuilder builder = this.indexToToolExecutionRequestBuilder.computeIfAbsent(
                        toolCall.index(),
                        idx -> new ToolExecutionRequestBuilder()
                );

                // 累积工具ID
                if (toolCall.id() != null) {
                    builder.idBuilder.append(toolCall.id());
                }

                // 累积工具名称和参数
                FunctionCall functionCall = toolCall.function();
                if (functionCall.name() != null) {
                    builder.nameBuilder.append(functionCall.name());
                }

                if (functionCall.arguments() != null) {
                    builder.argumentsBuilder.append(functionCall.arguments());
                }
            }
        }
    }

    /**
     * 将补全API的部分流式响应添加到构建器中。
     * 
     * <p><b>注意：</b> 这是用于旧版补全API的方法，不是聊天API。
     * 只处理文本内容，不支持工具调用。
     * 
     * @param partialResponse 来自OpenAI补全API的部分流式响应
     */
    public void append(CompletionResponse partialResponse) {
        if (partialResponse == null) {
            return;
        }

        // 更新token使用量
        Usage usage = partialResponse.usage();
        if (usage != null) {
            this.tokenUsage.set(tokenUsageFrom(usage));
        }

        // 处理选择项
        List<CompletionChoice> choices = partialResponse.choices();
        if (choices == null || choices.isEmpty()) {
            return;
        }

        CompletionChoice completionChoice = choices.get(0);
        if (completionChoice == null) {
            return;
        }

        // 设置完成原因
        String finishReason = completionChoice.finishReason();
        if (finishReason != null) {
            this.finishReason.set(finishReasonFrom(finishReason));
        }

        // 累积文本令牌
        String token = completionChoice.text();
        if (token != null) {
            this.contentBuilder.append(token);
        }
    }

    /**
     * 构建最终的ChatResponse对象。
     * 
     * <p><b>构建逻辑：</b>
     * <ol>
     *   <li>创建包含所有元数据的响应元数据对象</li>
     *   <li>检查是否有旧版function_call格式的工具调用</li>
     *   <li>检查是否有新版tool_calls格式的工具调用</li>
     *   <li>如果只有文本内容，创建纯文本响应</li>
     *   <li>如果没有内容，返回null</li>
     * </ol>
     * 
     * <p><b>返回值：</b> 可能返回null（如果没有内容）。
     * 
     * @return 构建的ChatResponse对象，如果没有内容则返回null
     */
    public ChatResponse build() {
        // 构建响应元数据
        OpenAiChatResponseMetadata chatResponseMetadata = OpenAiChatResponseMetadata.builder()
                .id(id.get())
                .modelName(model.get())
                .tokenUsage(tokenUsage.get())
                .finishReason(finishReason.get())
                .created(created.get())
                .serviceTier(serviceTier.get())
                .systemFingerprint(systemFingerprint.get())
                .build();

        // 获取累积的文本内容
        String text = contentBuilder.toString();

        // 处理旧版function_call格式
        String toolName = toolNameBuilder.toString();
        if (!toolName.isEmpty()) {
            ToolExecutionRequest toolExecutionRequest = ToolExecutionRequest.builder()
                    .name(toolName)
                    .arguments(toolArgumentsBuilder.toString())
                    .build();

            // 创建包含工具调用的AI消息
            AiMessage aiMessage = isNullOrBlank(text) ?
                    AiMessage.from(toolExecutionRequest) :
                    AiMessage.from(text, singletonList(toolExecutionRequest));

            return ChatResponse.builder()
                    .aiMessage(aiMessage)
                    .metadata(chatResponseMetadata)
                    .build();
        }

        // 处理新版tool_calls格式（支持并行工具调用）
        if (!indexToToolExecutionRequestBuilder.isEmpty()) {
            List<ToolExecutionRequest> toolExecutionRequests = indexToToolExecutionRequestBuilder.values().stream()
                    .map(it -> ToolExecutionRequest.builder()
                            .id(it.idBuilder.toString())
                            .name(it.nameBuilder.toString())
                            .arguments(it.argumentsBuilder.toString())
                            .build())
                    .collect(toList());

            // 创建包含多个工具调用的AI消息
            AiMessage aiMessage = isNullOrBlank(text) ?
                    AiMessage.from(toolExecutionRequests) :
                    AiMessage.from(text, toolExecutionRequests);

            return ChatResponse.builder()
                    .aiMessage(aiMessage)
                    .metadata(chatResponseMetadata)
                    .build();
        }

        // 处理纯文本响应
        if (!isNullOrBlank(text)) {
            AiMessage aiMessage = AiMessage.from(text);
            return ChatResponse.builder()
                    .aiMessage(aiMessage)
                    .metadata(chatResponseMetadata)
                    .build();
        }

        // 没有内容
        return null;
    }

    /**
     * 内部类：用于构建单个工具执行请求。
     * 
     * <p><b>用途：</b> 在流式响应中累积单个工具的ID、名称和参数。
     * 每个工具调用都有自己的构建器实例。
     */
    private static class ToolExecutionRequestBuilder {

        /** 累积工具ID */
        private final StringBuffer idBuilder = new StringBuffer();
        
        /** 累积工具名称 */
        private final StringBuffer nameBuilder = new StringBuffer();
        
        /** 累积工具参数（JSON字符串） */
        private final StringBuffer argumentsBuilder = new StringBuffer();
    }
}
