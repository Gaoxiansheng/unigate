package io.unigate.model.unified;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.Data;

/** 统一消息：content 支持纯文本或 content parts（多模态/tool_result）。 */
@Data
public class UnifiedMessage {
    /** system / user / assistant / tool */
    private String role;
    /** 文本内容（若使用 parts，此项为拼接后的文本，用于审计） */
    private String text;
    /** 原始 content 节点（string 或 array） */
    private JsonNode content;
    /** tool 消息对应的 tool_call_id */
    private String toolCallId;
    /** assistant 消息携带的工具调用 */
    private List<UnifiedToolCall> toolCalls;
    /** 可选的名称 */
    private String name;

    public static UnifiedMessage of(String role, String text) {
        UnifiedMessage m = new UnifiedMessage();
        m.setRole(role);
        m.setText(text);
        return m;
    }
}
