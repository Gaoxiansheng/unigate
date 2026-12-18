package io.unigate.protocol;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import io.unigate.model.unified.UnifiedMessage;
import io.unigate.model.unified.UnifiedTool;
import io.unigate.model.unified.UnifiedToolCall;
import io.unigate.util.Json;

/** 通用消息/工具解析辅助，供各编解码器与适配器复用。 */
public final class MessageParser {
    private MessageParser() {}

    /** 解析 OpenAI 风格 messages 数组。 */
    public static List<UnifiedMessage> parseOpenAIMessages(JsonNode arr) {
        List<UnifiedMessage> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode m : arr) {
            UnifiedMessage um = new UnifiedMessage();
            um.setRole(m.path("role").asText("user"));
            um.setName(m.hasNonNull("name") ? m.get("name").asText() : null);
            JsonNode content = m.get("content");
            um.setContent(content);
            um.setText(extractText(content));
            if (m.has("tool_call_id")) um.setToolCallId(m.get("tool_call_id").asText());
            JsonNode tcs = m.get("tool_calls");
            if (tcs != null && tcs.isArray()) {
                List<UnifiedToolCall> calls = new ArrayList<>();
                for (JsonNode tc : tcs) {
                    UnifiedToolCall c = new UnifiedToolCall();
                    c.setId(tc.path("id").asText(null));
                    c.setType("function");
                    JsonNode fn = tc.path("function");
                    c.setName(fn.path("name").asText(null));
                    c.setArguments(fn.path("arguments").asText("{}"));
                    calls.add(c);
                }
                um.setToolCalls(calls);
            }
            out.add(um);
        }
        return out;
    }

    /** 解析 OpenAI 风格 tools 数组。 */
    public static List<UnifiedTool> parseOpenAITools(JsonNode arr) {
        List<UnifiedTool> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode t : arr) {
            if (!"function".equals(t.path("type").asText("function"))) continue;
            UnifiedTool tool = new UnifiedTool();
            JsonNode fn = t.path("function");
            tool.setName(fn.path("name").asText(null));
            tool.setDescription(fn.hasNonNull("description") ? fn.get("description").asText() : null);
            tool.setParameters(fn.get("parameters"));
            out.add(tool);
        }
        return out;
    }

    /** 从 content（string 或 parts 数组）中提取可读文本，用于审计与降级。 */
    public static String extractText(JsonNode content) {
        if (content == null || content.isNull()) return "";
        if (content.isTextual()) return content.asText();
        if (content.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode part : content) {
                if (part.isTextual()) { sb.append(part.asText()); continue; }
                if (part.hasNonNull("text")) sb.append(part.get("text").asText());
            }
            return sb.toString();
        }
        return content.asText();
    }
}
