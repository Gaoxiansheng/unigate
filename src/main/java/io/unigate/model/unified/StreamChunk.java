package io.unigate.model.unified;

import java.util.List;

import lombok.Data;

/** 统一流式增量块（各上游 SSE 归一化后的中间表示）。 */
@Data
public class StreamChunk {
    private String id;
    private String model;
    /** 增量文本内容 */
    private String deltaText;
    /** 增量工具调用 */
    private List<UnifiedToolCall> deltaToolCalls;
    /** 本块角色（仅首块） */
    private String deltaRole;
    /** 结束原因，非空表示该 choice 结束 */
    private String finishReason;
    /** 结束块携带的 usage */
    private Usage usage;
    /** 是否为 [DONE] 信号 */
    private boolean done;
    /** 原始事件名（Anthropic 使用） */
    private String eventType;
    /** 原始 JSON，便于透传特有字段 */
    private String raw;

    public static StreamChunk done() {
        StreamChunk c = new StreamChunk();
        c.setDone(true);
        return c;
    }
}
