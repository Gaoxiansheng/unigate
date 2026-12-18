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

/** OpenAI Chat Completions 协议编解码。 */
@Component
public class OpenAIChatCodec implements ProtocolCodec {
    private static final ObjectMapper M = Json.mapper();

    @Override
    public String name() { return "openai"; }

    @Override
    public UnifiedRequest decodeRequest(JsonNode body) {
        UnifiedRequest r = new UnifiedRequest();
        r.setSourceProtocol("openai");
        r.setModel(body.path("model").asText(null));
        r.setMessages(MessageParser.parseOpenAIMessages(body.get("messages")));
        if (body.hasNonNull("temperature")) r.setTemperature(body.get("temperature").asDouble());
        if (body.hasNonNull("top_p")) r.setTopP(body.get("top_p").asDouble());
        if (body.hasNonNull("max_tokens")) r.setMaxTokens(body.get("max_tokens").asInt());
        else if (body.hasNonNull("max_completion_tokens")) r.setMaxTokens(body.get("max_completion_tokens").asInt());
        if (body.hasNonNull("stream")) r.setStream(body.get("stream").asBoolean());
        if (body.has("tools")) r.setTools(MessageParser.parseOpenAITools(body.get("tools")));
        if (body.has("tool_choice")) r.setToolChoice(body.get("tool_choice"));
        if (body.hasNonNull("user")) r.setUser(body.get("user").asText());
        if (body.has("response_format")) r.setResponseFormat(body.get("response_format"));
        return r;
    }

    @Override
    public JsonNode encodeResponse(UnifiedResponse resp) {
        ObjectNode root = M.createObjectNode();
        root.put("id", resp.getId() != null ? resp.getId() : "chatcmpl-" + UUID.randomUUID());
        root.put("object", "chat.completion");
        root.put("created", resp.getCreated() > 0 ? resp.getCreated() : System.currentTimeMillis() / 1000);
        root.put("model", resp.getModel());
        ArrayNode choices = root.putArray("choices");
        if (resp.getChoices() != null) {
            for (UnifiedChoice c : resp.getChoices()) {
                ObjectNode ch = choices.addObject();
                ch.put("index", c.getIndex());
                ch.put("finish_reason", c.getFinishReason());
                ObjectNode msg = ch.putObject("message");
                msg.put("role", c.getMessage() != null && c.getMessage().getRole() != null ? c.getMessage().getRole() : "assistant");
                msg.put("content", c.getMessage() != null ? c.getMessage().getText() : "");
                if (c.getMessage() != null && c.getMessage().getToolCalls() != null && !c.getMessage().getToolCalls().isEmpty()) {
                    ArrayNode tcs = msg.putArray("tool_calls");
                    for (UnifiedToolCall tc : c.getMessage().getToolCalls()) {
                        ObjectNode t = tcs.addObject();
                        t.put("id", tc.getId());
                        t.put("type", "function");
                        ObjectNode fn = t.putObject("function");
                        fn.put("name", tc.getName());
                        fn.put("arguments", tc.getArguments());
                    }
                }
            }
        }
        if (resp.getUsage() != null) {
            ObjectNode u = root.putObject("usage");
            u.put("prompt_tokens", resp.getUsage().getPromptTokens());
            u.put("completion_tokens", resp.getUsage().getCompletionTokens());
            u.put("total_tokens", resp.getUsage().getTotalTokens());
        }
        return root;
    }

    @Override
    public String encodeStreamChunk(StreamChunk chunk) {
        if (chunk.isDone()) return "data: [DONE]\n\n";
        ObjectNode root = M.createObjectNode();
        root.put("id", chunk.getId() != null ? chunk.getId() : "chatcmpl-" + UUID.randomUUID());
        root.put("object", "chat.completion.chunk");
        root.put("created", System.currentTimeMillis() / 1000);
        root.put("model", chunk.getModel());
        ArrayNode choices = root.putArray("choices");
        ObjectNode ch = choices.addObject();
        ch.put("index", 0);
        ch.put("finish_reason", chunk.getFinishReason());
        ObjectNode delta = ch.putObject("delta");
        if (chunk.getDeltaRole() != null) delta.put("role", chunk.getDeltaRole());
        if (chunk.getDeltaText() != null) delta.put("content", chunk.getDeltaText());
        if (chunk.getDeltaToolCalls() != null && !chunk.getDeltaToolCalls().isEmpty()) {
            ArrayNode tcs = delta.putArray("tool_calls");
            for (UnifiedToolCall tc : chunk.getDeltaToolCalls()) {
                ObjectNode t = tcs.addObject();
                if (tc.getId() != null) t.put("id", tc.getId());
                t.put("type", "function");
                ObjectNode fn = t.putObject("function");
                if (tc.getName() != null) fn.put("name", tc.getName());
                if (tc.getArguments() != null) fn.put("arguments", tc.getArguments());
            }
        }
        if (chunk.getUsage() != null) {
            ObjectNode u = root.putObject("usage");
            u.put("prompt_tokens", chunk.getUsage().getPromptTokens());
            u.put("completion_tokens", chunk.getUsage().getCompletionTokens());
            u.put("total_tokens", chunk.getUsage().getTotalTokens());
        }
        return "data: " + root.toString() + "\n\n";
    }
}
