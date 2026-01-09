package dev.langchain4j.internal;

import dev.langchain4j.Internal;
import dev.langchain4j.agent.tool.ToolExecutionRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static dev.langchain4j.internal.Utils.isNotNullOrBlank;
import static dev.langchain4j.internal.Utils.isNotNullOrEmpty;

@Internal
// TODO location
// TODO name
/**
 * 工具执行请求构建器
 * 用于构建和管理工具执行请求，支持流式处理工具参数的逐步累积
 * 支持并行工具调用场景
 */
public class ToolExecutionRequestBuilder {

    /** 当前工具的索引（用于并行工具调用） */
    private final AtomicReference<Integer> index;

    /** 工具调用的唯一标识符 */
    private final AtomicReference<String> id = new AtomicReference<>();
    /** 要调用的工具名称 */
    private final AtomicReference<String> name = new AtomicReference<>();
    /** 工具参数（JSON字符串，逐步累积） */
    private final StringBuffer arguments = new StringBuffer();

    /** 所有已构建的工具执行请求列表 */
    private final List<ToolExecutionRequest> allToolExecutionRequests = new ArrayList<>();

    /**
     * 默认构造函数，初始索引为0
     */
    public ToolExecutionRequestBuilder() {
        this(0);
    }

    /**
     * 指定初始索引的构造函数
     * @param index 工具执行的初始索引
     */
    public ToolExecutionRequestBuilder(int index) {
        this.index = new AtomicReference(index);
    }

    /**
     * 获取当前工具的索引
     * @return 工具索引
     */
    public int index() {
        return index.get();
    }

    /**
     * 更新工具索引
     * @param index 新的索引值，如果为null则不更新
     * @return 更新后的索引值
     */
    public int updateIndex(Integer index) {
        if (index != null) {
            this.index.set(index);
        }
        return this.index.get();
    }

    /**
     * 获取工具调用的唯一标识符
     * @return 工具ID
     */
    public String id() {
        return id.get();
    }

    /**
     * 更新工具调用的ID
     * @param id 新的ID值，如果为空或null则不更新
     * @return 更新后的ID值
     */
    public String updateId(String id) {
        if (isNotNullOrBlank(id)) {
            this.id.set(id);
        }
        return this.id.get();
    }

    /**
     * 获取工具名称
     * @return 工具名称
     */
    public String name() {
        return name.get();
    }

    /**
     * 更新工具名称
     * @param name 新的工具名称，如果为空或null则不更新
     * @return 更新后的工具名称
     */
    public String updateName(String name) {
        if (isNotNullOrBlank(name)) {
            this.name.set(name);
        }
        return this.name.get();
    }

    /**
     * 追加工具参数（支持流式处理）
     * 用于逐步累积JSON格式的工具参数
     * @param partialArguments 部分参数字符串，如果为空或null则不追加
     */
    public void appendArguments(String partialArguments) {
        if (isNotNullOrEmpty(partialArguments)) {
            arguments.append(partialArguments);
        }
    }

    /**
     * 构建工具执行请求
     * 将当前累积的参数和信息构建成ToolExecutionRequest对象，
     * 并将其添加到请求列表中，最后重置构建器状态
     * @return 构建完成的工具执行请求对象
     */
    public ToolExecutionRequest build() {
        // TODO store it till complete response?
        String arguments = this.arguments.toString();
        ToolExecutionRequest toolExecutionRequest = ToolExecutionRequest.builder()
                .id(id.get())
                .name(name.get())
                .arguments(arguments.isEmpty() ? "{}" : arguments)
                .build();
        allToolExecutionRequests.add(toolExecutionRequest); // TODO method name, rethink
        reset();
        return toolExecutionRequest;
    }

    /**
     * 重置构建器状态
     * 清空ID、名称和参数，为下一个工具执行请求做准备
     */
    private void reset() {
        id.set(null);
        name.set(null);
        arguments.setLength(0);
    }

    /**
     * 检查是否存在工具执行请求
     * @return 如果存在已构建的请求或当前正在构建的请求则返回true
     */
    public boolean hasToolExecutionRequests() {
        return !allToolExecutionRequests.isEmpty() || name.get() != null;
    }

    /**
     * 获取所有已构建的工具执行请求列表
     * @return 工具执行请求列表
     */
    public List<ToolExecutionRequest> allToolExecutionRequests() {
        return allToolExecutionRequests;
    }
}
