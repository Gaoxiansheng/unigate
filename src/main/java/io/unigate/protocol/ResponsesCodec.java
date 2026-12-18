package io.unigate.protocol;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.unigate.model.unified.*;
import io.unigate.util.Json;
import org.springframework.stereotype.Component;

/** OpenAI Responses API 协议编解码（下游入口 /v1/responses）。 */
@Component
public class ResponsesCodec implements ProtocolCodec {
    private static final ObjectMapper M = Json.mapper();

    @Override
    public String name() { return "responses"; }

    @Override
    public UnifiedRequest decodeRequest(JsonNode body) {
        UnifiedRequest r = new UnifiedRequest();
        r.setSourceProtocol("responses");
        r.setModel(body.path("model").asText(null));
        if (body.hasNonNull("max_output_tokens")) r.setMaxTokens(body.get("max_output_tokens").asInt());
        if (body.hasNonNull("temperature")) r.setTemperature(body.get("temperature").asDouble());
        if (body.hasNonNull("top_p")) r.setTopP(body.get("top_p").asDouble());
        if (body.hasNonNull("stream")) r.setStream(body.get("stream").asBoolean());
        if (body.hasNonNull("instructions")) {
            // instructions 等价于 system
            List<UnifiedMessage> msgs = new ArrayList<>();
            msgs.add(UnifiedMessage.of("system", body.get("instructions").asText()));
            JsonNode input = body.get("input");
            msgs.addAll(parseResponsesInput(input));
            r.setMessages(msgs);
        } else {
            r.setMessages(parseResponsesInput(body.get("input")));
        }
        if (body.has("tools")) r.setTools(MessageParser.parseOpenAITools(normalizeTools(body.get("tools"))));
        return r;
    }

    /** Responses 的 tools 与 chat 基本一致，个别用 function 顶层包裹。 */
    private JsonNode normalizeTools(JsonNode tools) {
        return tools;
    }

    private List<UnifiedMessage> parseResponsesInput(JsonNode input) {
        List<UnifiedMessage> out = new ArrayList<>();
        if (input == null) return out;
        if (input.isTextual()) {
            out.add(UnifiedMessage.of("user", input.asText()));
            return out;
        }
        if (input.isArray()) {
            for (JsonNode item : input) {
                if (item.isTextual()) { out.add(UnifiedMessage.of("user", item.asText())); continue; }
                String type = item.path("type").asText("message");
                String role = item.path("role").asText("user");
                if ("function_call_output".equals(type)) {
                    UnifiedMessage m = UnifiedMessage.of("tool", MessageParser.extractText(item.get("output")));
                    m.setToolCallId(item.path("call_id").asText(null));
                    out.add(m);
                } else {
                    UnifiedMessage m = UnifiedMessage.of(role, MessageParser.extractText(item.get("content")));
                    out.add(m);
                }
            }
        }
        return out;
    }

    @Override
    public JsonNode encodeResponse(UnifiedResponse resp) {
        ObjectNode root = M.createObjectNode();
        root.put("id", resp.getId() != null ? resp.getId() : "resp_" + java.util.UUID.randomUUID());
        root.put("object", "response");
        root.put("created_at", resp.getCreated() > 0 ? resp.getCreated() : System.currentTimeMillis() / 1000);
        root.put("status", "completed");
        root.put("model", resp.getModel());
        ArrayNode out = root.putArray("output");
        if (resp.getChoices() != null) for (UnifiedChoice c : resp.getChoices()) {
            if (c.getMessage() == null) continue;
            ObjectNode msg = out.addObject();
            msg.put("type", "message");
            msg.put("role", "assistant");
            msg.put("status", "completed");
            ArrayNode content = msg.putArray("content");
            ObjectNode text = content.addObject();
            text.put("type", "output_text");
            text.put("text", c.getMessage().getText());
            if (c.getMessage().getToolCalls() != null) for (UnifiedToolCall tc : c.getMessage().getToolCalls()) {
                ObjectNode call = out.addObject();
                call.put("type", "function_call");
                call.put("call_id", tc.getId());
                call.put("name", tc.getName());
                call.put("arguments", tc.getArguments());
            }
        }
        if (resp.getUsage() != null) {
            ObjectNode u = root.putObject("usage");
            u.put("input_tokens", resp.getUsage().getPromptTokens());
            u.put("output_tokens", resp.getUsage().getCompletionTokens());
            u.put("total_tokens", resp.getUsage().getTotalTokens());
        }
        return root;
    }

    @Override
    public String encodeStreamChunk(StreamChunk chunk) {
        if (chunk.isDone()) return "data: {\"type\":\"response.completed\"}\n\n";
        ObjectNode d = M.createObjectNode();
        if (chunk.getDeltaText() != null) {
            d.put("type", "response.output_text.delta");
            d.put("delta", chunk.getDeltaText());
        } else {
            d.put("type", "response.output_text.delta");
            d.put("delta", "");
        }
        return "data: " + d + "\n\n";
    }
}
