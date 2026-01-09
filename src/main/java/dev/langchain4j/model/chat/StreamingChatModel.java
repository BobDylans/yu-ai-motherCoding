package dev.langchain4j.model.chat;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.ModelProvider;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.request.DefaultChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static dev.langchain4j.model.ModelProvider.OTHER;
import static dev.langchain4j.model.chat.ChatModelListenerUtils.onRequest;
import static dev.langchain4j.model.chat.ChatModelListenerUtils.onResponse;

/**
 * 表示具有聊天API并且可以逐个令牌流式响应的语言模型。
 * 
 * <p><b>流式行为：</b> 与返回完整响应的 {@link ChatModel} 不同，
 * 此模型逐个令牌流式响应，允许实时处理和显示模型生成时的输出。
 * 
 * <p><b>主要API：</b> 使用 {@link #chat(ChatRequest, StreamingChatResponseHandler)} 发送
 * 聊天请求并通过回调接收流式响应。
 * 
 * <p><b>实现说明：</b>
 * <ul>
 *   <li>实现应该异步处理流式</li>
 *   <li>回调可能从不同线程调用</li>
 *   <li>处理器负责管理流式生命周期</li>
 * </ul>
 *
 * @see ChatModel
 * @see StreamingChatResponseHandler
 */
public interface StreamingChatModel {

    /**
     * 向语言模型发送聊天请求并流式响应。
     * 
     * <p><b>执行流程：</b>
     * <ol>
     *   <li>将默认请求参数与提供的参数合并</li>
     *   <li>通知已注册的监听器关于请求</li>
     *   <li>委托给 {@link #doChat(ChatRequest, StreamingChatResponseHandler)} 进行实际流式</li>
     *   <li>包装处理器以通知监听器关于响应和错误</li>
     * </ol>
     * 
     * <p><b>异步性：</b> 此方法立即返回。响应通过提供的
     * {@link StreamingChatResponseHandler} 的回调传递。
     * 
     * <p><b>监听器集成：</b> 所有注册的 {@link ChatModelListener} 都会被通知
     * 关于请求、响应以及发生的任何错误。
     *
     * @param chatRequest 包含所有LLM输入的 {@link ChatRequest}（消息、工具、参数）
     * @param handler     将处理流式响应回调的 {@link StreamingChatResponseHandler}
     */
    default void chat(ChatRequest chatRequest, StreamingChatResponseHandler handler) {

        ChatRequest finalChatRequest = ChatRequest.builder()
                .messages(chatRequest.messages())
                .parameters(defaultRequestParameters().overrideWith(chatRequest.parameters()))
                .build();

        List<ChatModelListener> listeners = listeners();
        Map<Object, Object> attributes = new ConcurrentHashMap<>();

        StreamingChatResponseHandler observingHandler = new StreamingChatResponseHandler() {

            @Override
            public void onPartialResponse(String partialResponse) {
                handler.onPartialResponse(partialResponse);
            }

            @Override
            public void onPartialToolExecutionRequest(int index, ToolExecutionRequest partialToolExecutionRequest) {
                handler.onPartialToolExecutionRequest(index, partialToolExecutionRequest);
            }

            @Override
            public void onCompleteToolExecutionRequest(int index, ToolExecutionRequest completeToolExecutionRequest) {
                handler.onCompleteToolExecutionRequest(index, completeToolExecutionRequest);
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
                onResponse(completeResponse, finalChatRequest, provider(), attributes, listeners);
                handler.onCompleteResponse(completeResponse);
            }

            @Override
            public void onError(Throwable error) {
                ChatModelListenerUtils.onError(error, finalChatRequest, provider(), attributes, listeners);
                handler.onError(error);
            }
        };

        onRequest(finalChatRequest, provider(), attributes, listeners);
        doChat(finalChatRequest, observingHandler);
    }

    default void doChat(ChatRequest chatRequest, StreamingChatResponseHandler handler) {
        throw new RuntimeException("Not implemented");
    }

    default ChatRequestParameters defaultRequestParameters() {
        return DefaultChatRequestParameters.EMPTY;
    }

    default List<ChatModelListener> listeners() {
        return List.of();
    }

    default ModelProvider provider() {
        return OTHER;
    }

    default void chat(String userMessage, StreamingChatResponseHandler handler) {

        ChatRequest chatRequest = ChatRequest.builder()
                .messages(UserMessage.from(userMessage))
                .build();

        chat(chatRequest, handler);
    }

    default void chat(List<ChatMessage> messages, StreamingChatResponseHandler handler) {

        ChatRequest chatRequest = ChatRequest.builder()
                .messages(messages)
                .build();

        chat(chatRequest, handler);
    }

    default Set<Capability> supportedCapabilities() {
        return Set.of();
    }
}
