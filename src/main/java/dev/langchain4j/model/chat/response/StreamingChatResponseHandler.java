package dev.langchain4j.model.chat.response;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.StreamingChatModel;

/**
 * 表示来自 {@link StreamingChatModel} 的流式响应的处理器。
 * 
 * <p><b>回调生命周期：</b>
 * <ol>
 *   <li>对文本令牌零次或多次调用 {@link #onPartialResponse(String)}</li>
 *   <li>对工具请求零次或多次调用 {@link #onPartialToolExecutionRequest(int, ToolExecutionRequest)}</li>
 *   <li>对完整工具零次或多次调用 {@link #onCompleteToolExecutionRequest(int, ToolExecutionRequest)}</li>
 *   <li>调用 {@link #onCompleteResponse(ChatResponse)} 或 {@link #onError(Throwable)} 之一</li>
 * </ol>
 * 
 * <p><b>线程安全性：</b> 回调可能从不同线程调用。实现
 * 应该是线程安全的或同步访问共享状态。
 *
 * @see StreamingChatModel
 */
public interface StreamingChatResponseHandler {

    /**
     * 在流式过程中每次模型生成部分响应令牌时调用。
     * 
     * <p><b>执行顺序：</b> 当令牌从模型到达时重复调用此方法。
     * 
     * <p><b>文本与工具响应：</b> 此方法仅对文本响应调用。
     * 如果模型决定执行工具，将使用工具执行请求调用 {@link #onCompleteResponse(ChatResponse)}，
     * 而不会调用此方法。
     * 
     * <p><b>示例：</b> 对于响应"Hello world"，可能调用3次：
     * <ul>
     *   <li>onPartialResponse("Hello")</li>
     *   <li>onPartialResponse(" world")</li>
     *   <li>onPartialResponse("!")</li>
     * </ul>
     *
     * @param partialResponse 部分响应令牌（通常是单个令牌或小文本块）
     */
    void onPartialResponse(String partialResponse);

    /**
     * 在流式过程中一旦部分工具执行请求信息可用时调用。
     * 
     * <p><b>执行顺序：</b> 在工具信息流式传入时调用，在工具请求完成之前。
     * 
     * <p><b>多次调用：</b> 可以多次调用，用于：
     * <ul>
     *   <li>不同的工具执行请求（不同的索引）</li>
     *   <li>相同的工具请求，随着更多信息到达（流式工具参数）</li>
     * </ul>
     * 
     * <p><b>部分数据：</b> 提供的 {@link ToolExecutionRequest} 可能有不完整或null字段
     * （例如，参数可能是部分JSON）。使用 {@link #onCompleteToolExecutionRequest(int, ToolExecutionRequest)}
     * 来获取完整的工具请求。
     * 
     * <p><b>示例：</b> 对于带参数的工具请求，随着JSON参数流式传入，可能多次调用：
     * <ul>
     *   <li>onPartialToolExecutionRequest(0, 带id="call_123", name="search", arguments="{"的ToolExecutionRequest)</li>
     *   <li>onPartialToolExecutionRequest(0, 带arguments="{\"query\""的ToolExecutionRequest)</li>
     *   <li>onPartialToolExecutionRequest(0, 带arguments="{\"query\": \"hello\"}"的ToolExecutionRequest)</li>
     * </ul>
     * 
     * @param index 工具执行请求的索引（用于多个并行工具调用）
     * @param partialToolExecutionRequest 带有不完整数据的部分工具执行请求
     */
    default void onPartialToolExecutionRequest(int index, ToolExecutionRequest partialToolExecutionRequest) {
    }

    /**
     * 一旦单个工具执行请求完全接收并解析后调用。
     * 
     * <p><b>执行顺序：</b> 在工具执行请求完成后调用，在工具执行之前。
     * 
     * <p><b>多次调用：</b> 如果并行请求多个工具，可以多次调用。
     * 每次调用代表一个完整的工具执行请求。
     * 
     * <p><b>完整数据：</b> 提供的 {@link ToolExecutionRequest} 具有所有必需字段：
     * <ul>
     *   <li>id：此工具调用的唯一标识符</li>
     *   <li>name：要执行的工具名称</li>
     *   <li>arguments：工具的完整JSON参数</li>
     * </ul>
     * 
     * <p><b>示例：</b> 对于两个并行工具调用：
     * <ul>
     *   <li>onCompleteToolExecutionRequest(0, ToolExecutionRequest(id="call_1", name="search", arguments="..."))</li>
     *   <li>onCompleteToolExecutionRequest(1, ToolExecutionRequest(id="call_2", name="calculate", arguments="..."))</li>
     * </ul>
     * 
     * @param index 工具执行请求的索引（用于多个并行工具调用）
     * @param completeToolExecutionRequest 完整且完全解析的工具执行请求
     */
    default void onCompleteToolExecutionRequest(int index, ToolExecutionRequest completeToolExecutionRequest) {
    }

    /**
     * 当模型完成流式响应时调用。
     * 
     * <p><b>执行顺序：</b> 在流式结束时调用一次，在所有令牌和工具请求之后。
     * 
     * <p><b>响应内容：</b> 完整响应可通过以下方式获取：
     * <ul>
     *   <li>{@link ChatResponse#aiMessage()} - 包含文本和/或工具请求的AI消息</li>
     *   <li>{@link ChatResponse#metadata()} - 包含令牌使用和完成原因的元数据</li>
     * </ul>
     * 
     * <p><b>文本与工具响应：</b>
     * <ul>
     *   <li>对于文本响应：{@link AiMessage#text()} 包含完整的连接响应</li>
     *   <li>对于工具响应：{@link AiMessage#toolExecutionRequests()} 包含工具调用</li>
     *   <li>对于混合响应：文本和工具请求都可能存在</li>
     * </ul>
     * 
     * <p><b>示例：</b>
     * <pre>
     * ChatResponse response = ...;
     * AiMessage message = response.aiMessage();
     * if (message.hasToolExecutionRequests()) {
     *     // 处理工具执行
     *     List<ToolExecutionRequest> tools = message.toolExecutionRequests();
     * } else {
     *     // 处理文本响应
     *     String text = message.text();
     * }
     * </pre>
     *
     * @param completeResponse 来自模型的完整响应，包含最终消息和元数据
     */
    void onCompleteResponse(ChatResponse completeResponse);

    /**
     * 在流式过程中发生错误时调用。
     * 
     * <p><b>执行顺序：</b> 如果发生错误，调用此方法而不是 {@link #onCompleteResponse(ChatResponse)}。
     * 
     * <p><b>错误类型：</b> 可能包括：
     * <ul>
     *   <li>网络错误（连接失败、超时）</li>
     *   <li>API错误（无效请求、速率限制）</li>
     *   <li>解析错误（无效响应格式）</li>
     *   <li>处理器错误（回调中的异常）</li>
     * </ul>
     * 
     * <p><b>部分数据：</b> 如果在流式中间发生错误，一些部分响应可能已经
     * 通过 {@link #onPartialResponse(String)} 传递。
     *
     * @param error 流式过程中发生的错误
     */
    void onError(Throwable error);
}
