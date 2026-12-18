package io.unigate.protocol;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.unigate.model.unified.*;
import io.unigate.util.Json;
import org.springframework.stereotype.Component;

/** Anthropic Messages 协议编解码（下游入口 /v1/messages）。 */
@Component
public class AnthropicCodec implements ProtocolCodec {
    private static final ObjectMapper M = Json.mapper();

    @Override
    public String name() { return "anthropic"; }

    @Override
    public UnifiedRequest decodeRequest(JsonNode body) {
        UnifiedRequest r = new UnifiedRequest();
        r.setSourceProtocol("anthropic");
        r.setModel(body.path("model").asText(null));
        if (body.hasNonNull("max_tokens")) r.setMaxTokens(body.get("max_tokens").asInt());
        if (body.hasNonNull("temperature")) r.setTemperature(body.get("temperature").asDouble());
        if (body.hasNonNull("top_p")) r.setTopP(body.get("top_p").asDouble());
        if (body.hasNonNull("stream")) r.setStream(body.get("stream").asBoolean());

        List<UnifiedMessage> msgs = new ArrayList<>();
        // system 可为字符串或 content blocks
        JsonNode system = body.get("system");
        if (system != null && !system.isNull()) {
            msgs.add(UnifiedMessage.of("system", MessageParser.extractText(system)));
        }
        JsonNode messages = body.get("messages");
        if (messages != null && messages.isArray()) {
            for (JsonNode m : messages) {
                String role = m.path("role").asText("user");
                JsonNode content = m.get("content");
                String text = MessageParser.extractText(content);
                // Anthropic tool_result 块
                List<UnifiedToolCall> toolCalls = new ArrayList<>();
                String toolCallId = null;
                if (content != null && content.isArray()) {
                    for (JsonNode part : content) {
                        if ("tool_use".equals(part.path("type").asText())) {
                            UnifiedToolCall tc = new UnifiedToolCall();
                            tc.setId(part.path("id").asText(null));
                            tc.setName(part.path("name").asText(null));
                            tc.setArguments(part.get("input") == null ? "{}" : part.get("input").toString());
                            toolCalls.add(tc);
                        } else if ("tool_result".equals(part.path("type").asText())) {
                            toolCallId = part.path("tool_use_id").asText(null);
                            text = MessageParser.extractText(part.get("content"));
                        }
                    }
                }
                UnifiedMessage um = UnifiedMessage.of(role, text);
                um.setContent(content);
                um.setToolCallId(toolCallId);
                if (!toolCalls.isEmpty()) um.setToolCalls(toolCalls);
                msgs.add(um);
            }
        }
        r.setMessages(msgs);

        List<UnifiedTool> tools = new ArrayList<>();
        JsonNode toolsNode = body.get("tools");
        if (toolsNode != null && toolsNode.isArray()) {
            for (JsonNode t : toolsNode) {
                UnifiedTool tool = new UnifiedTool();
                tool.setName(t.path("name").asText(null));
                tool.setDescription(t.hasNonNull("description") ? t.get("description").asText() : null);
                tool.setParameters(t.get("input_schema"));
                tools.add(tool);
            }
        }
        r.setTools(tools);
        return r;
    }

    @Override
    public JsonNode encodeResponse(UnifiedResponse resp) {
        ObjectNode root = M.createObjectNode();
        root.put("id", resp.getId() != null ? resp.getId() : "msg_" + UUID.randomUUID().toString().replace("-", ""));
        root.put("type", "message");
        root.put("role", "assistant");
        root.put("model", resp.getModel());
        root.put("stop_reason", mapFinish(resp.getChoices()));
        ArrayNode content = root.putArray("content");
        if (resp.getChoices() != null) for (UnifiedChoice c : resp.getChoices()) {
            if (c.getMessage() == null) continue;
            if (c.getMessage().getText() != null && !c.getMessage().getText().isEmpty()) {
                ObjectNode block = content.addObject();
                block.put("type", "text");
                block.put("text", c.getMessage().getText());
            }
            if (c.getMessage().getToolCalls() != null) for (UnifiedToolCall tc : c.getMessage().getToolCalls()) {
                ObjectNode block = content.addObject();
                block.put("type", "tool_use");
                block.put("id", tc.getId());
                block.put("name", tc.getName());
                block.put("input", tc.getArguments() == null ? M.createObjectNode() : Json.parse(tc.getArguments()));
            }
        }
        if (resp.getUsage() != null) {
            ObjectNode u = root.putObject("usage");
            u.put("input_tokens", resp.getUsage().getPromptTokens());
            u.put("output_tokens", resp.getUsage().getCompletionTokens());
        }
        return root;
    }

    private String mapFinish(List<UnifiedChoice> choices) {
        if (choices == null || choices.isEmpty() || choices.get(0).getFinishReason() == null) return "end_turn";
        return switch (choices.get(0).getFinishReason()) {
            case "tool_calls" -> "tool_use";
            case "length" -> "max_tokens";
            case "stop" -> "end_turn";
            default -> choices.get(0).getFinishReason();
        };
    }

    @Override
    public String encodeStreamChunk(StreamChunk chunk) {
        if (chunk.isDone()) {
            return event("message_stop", M.createObjectNode());
        }
        StringBuilder sb = new StringBuilder();
        if (chunk.getEventType() != null) {
            // 上游已是 Anthropic 事件，直接透传事件名与原始 data
            return "event: " + chunk.getEventType() + "\ndata: " + (chunk.getRaw() != null ? chunk.getRaw() : "{}") + "\n\n";
        }
        if (chunk.getUsage() != null) {
            ObjectNode d = M.createObjectNode();
            ObjectNode u = d.putObject("message").putObject("usage");
            u.put("input_tokens", chunk.getUsage().getPromptTokens());
            u.put("output_tokens", chunk.getUsage().getCompletionTokens());
            sb.append(event("message_delta", d));
        }
        if (chunk.getDeltaText() != null) {
            ObjectNode d = M.createObjectNode();
            d.put("type", "content_block_delta");
            d.put("index", 0);
            ObjectNode delta = d.putObject("delta");
            delta.put("type", "text_delta");
            delta.put("text", chunk.getDeltaText());
            sb.append(event("content_block_delta", d));
        }
        if (chunk.getDeltaToolCalls() != null) for (UnifiedToolCall tc : chunk.getDeltaToolCalls()) {
            ObjectNode d = M.createObjectNode();
            d.put("type", "content_block_delta");
            d.put("index", 0);
            ObjectNode delta = d.putObject("delta");
            delta.put("type", "input_json_delta");
            delta.put("partial_json", tc.getArguments());
            sb.append(event("content_block_delta", d));
        }
        if (chunk.getFinishReason() != null) {
            ObjectNode d = M.createObjectNode();
            d.put("type", "content_block_stop");
            d.put("index", 0);
            sb.append(event("content_block_stop", d));
        }
        return sb.toString();
    }

    private String event(String name, JsonNode data) {
        return "event: " + name + "\ndata: " + data + "\n\n";
    }
}
