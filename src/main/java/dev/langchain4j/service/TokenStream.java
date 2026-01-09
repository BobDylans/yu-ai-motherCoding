package dev.langchain4j.service;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.service.tool.ToolExecution;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 表示来自模型的令牌流，您可以订阅它并在以下情况接收更新：
 * 当有新的部分响应（通常是单个令牌）可用时，
 * 当模型完成流式传输时，或在流式传输过程中发生错误时。
 * 
 * <p>此接口实现了建造者模式，旨在作为 AI 服务中的返回类型。
 * 它允许在开始流处理之前流畅地配置流式回调。
 * 
 * <p><b>使用示例：</b>
 * <pre>
 * tokenStream
 *     .onPartialResponse(token -> System.out.println(token))
 *     .onCompleteResponse(response -> handleComplete(response))
 *     .onError(error -> handleError(error))
 *     .start();
 * </pre>
 * 
 * @see AiServiceTokenStream
 */
public interface TokenStream {

    /**
     * 注册一个回调来处理来自语言模型的部分响应（通常是单个令牌）。
     * 在流式传输过程中每次生成新令牌时都会调用此回调。
     *
     * <p><b>执行顺序：</b> 这通常是在流式传输过程中第一个被调用的回调。
     * 
     * <p><b>线程安全：</b> 在流式传输过程中，回调可能从不同的线程调用。
     *
     * @param partialResponseHandler 一个接受部分响应令牌的消费者
     * @return 此令牌流实例用于方法链式调用
     * @throws IllegalArgumentException 如果 partialResponseHandler 为 null
     */
    TokenStream onPartialResponse(Consumer<String> partialResponseHandler);

    /**
     * 注册一个回调来处理正在流式传输的部分工具执行请求。
     * 一旦部分工具信息可用，就会调用此回调。
     *
     * <p><b>执行顺序：</b> 可以为不同的工具调用或索引多次调用。
     * 
     * <p><b>注意：</b> 在工具执行请求完成之前调用此方法。
     *
     * @param toolExecutionRequestHandler 一个接受工具索引和部分工具执行请求的双消费者
     * @return 此令牌流实例用于方法链式调用
     */
    TokenStream onPartialToolExecutionRequest(BiConsumer<Integer, ToolExecutionRequest> toolExecutionRequestHandler);

    /**
     * 注册一个回调来处理完整的工具执行请求。
     * 当单个工具执行请求完全构建完成后调用此回调。
     *
     * <p><b>执行顺序：</b> 在工具执行请求完成后、执行工具之前调用。
     * 
     * <p><b>多个工具：</b> 如果请求了多个工具，可以多次调用。
     *
     * @param completedHandler 一个接受工具索引和完整工具执行请求的双消费者
     * @return 此令牌流实例用于方法链式调用
     */
    TokenStream onCompleteToolExecutionRequest(BiConsumer<Integer, ToolExecutionRequest> completedHandler);

    /**
     * 注册一个回调来处理来自 RAG（检索增强生成）的检索内容。
     * 如果使用 {@link RetrievalAugmentor} 检索到任何 {@link Content}，就会调用此回调。
     * 
     * <p><b>执行顺序：</b> 这在调用语言模型<b>之前</b>调用，
     * 允许您在 LLM 处理检索到的上下文之前对其进行处理。
     *
     * @param contentHandler 一个接受所有检索内容的消费者
     * @return 此令牌流实例用于方法链式调用
     */
    TokenStream onRetrieved(Consumer<List<Content>> contentHandler);

    /**
     * 注册一个回调来处理工具执行事件。
     * 在工具方法执行完成后、执行任何其他工具之前调用此回调。
     *
     * <p><b>执行顺序：</b> 在工具执行完成后、在 ReAct 循环中调用。
     * 
     * <p><b>多个工具：</b> 如果多个工具按顺序执行，可以多次调用。
     *
     * @param toolExecuteHandler 一个接受包含请求和结果的 {@link ToolExecution} 的消费者
     * @return 此令牌流实例用于方法链式调用
     */
    TokenStream onToolExecuted(Consumer<ToolExecution> toolExecuteHandler);

    /**
     * 注册一个回调来处理来自语言模型的完整响应。
     * 当语言模型完成流式传输响应时调用此回调。
     *
     * <p><b>执行顺序：</b> 在流式传输过程结束时、接收到所有令牌后调用。
     * 
     * <p><b>工具执行：</b> 如果模型请求工具执行，响应将包含
     * 带有 {@link dev.langchain4j.data.message.AiMessage#toolExecutionRequests()} 的 {@link ChatResponse#aiMessage()}。
     *
     * @param completeResponseHandler 一个接受完整 {@link ChatResponse} 的消费者
     * @return 此令牌流实例用于方法链式调用
     */
    TokenStream onCompleteResponse(Consumer<ChatResponse> completeResponseHandler);

    /**
     * 注册一个回调来处理流式传输过程中发生的错误。
     * 在流式传输过程中的任何时间点发生错误时都会调用此回调。
     *
     * <p><b>错误处理：</b> 如果未设置此方法，请使用 {@link #ignoreErrors()} 来抑制错误处理。
     * 
     * <p><b>互斥性：</b> 必须调用此方法或 {@link #ignoreErrors()} 中的一个且仅调用一次。
     *
     * @param errorHandler 一个接受 {@link Throwable} 错误的消费者
     * @return 此令牌流实例用于方法链式调用
     */
    TokenStream onError(Consumer<Throwable> errorHandler);

    /**
     * 在流式传输过程中抑制错误处理。
     * 流式传输过程中的所有错误都将被忽略，但会以 WARN 日志级别记录。
     *
     * <p><b>互斥性：</b> 必须调用此方法或 {@link #onError(Consumer)} 中的一个且仅调用一次。
     *
     * @return 此令牌流实例用于方法链式调用
     */
    TokenStream ignoreErrors();

    /**
     * 完成当前令牌流配置并开始处理。
     * 
     * <p><b>行为：</b>
     * <ul>
     *   <li>验证所有必需的回调都已注册</li>
     *   <li>异步向 LLM 发送请求</li>
     *   <li>开始响应流式传输过程</li>
     *   <li>为工具执行实现 ReAct（推理+行动）循环</li>
     * </ul>
     * 
     * <p><b>验证：</b> 如果出现以下情况，此方法将抛出 {@link IllegalConfigurationException}：
     * <ul>
     *   <li>{@link #onPartialResponse(Consumer)} 未被调用或被调用多次</li>
     *   <li>{@link #onCompleteResponse(Consumer)} 被调用多次</li>
     *   <li>{@link #onRetrieved(Consumer)} 被调用多次</li>
     *   <li>{@link #onToolExecuted(Consumer)} 被调用多次</li>
     *   <li>{@link #onError(Consumer)} 和 {@link #ignoreErrors()} 都未被调用或都被调用</li>
     * </ul>
     * 
     * @throws IllegalConfigurationException 如果配置验证失败
     */
    void start();
}
