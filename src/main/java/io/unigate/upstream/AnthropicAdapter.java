package io.unigate.upstream;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.unigate.model.entity.Channel;
import io.unigate.model.entity.ChannelKey;
import io.unigate.model.unified.*;
import io.unigate.util.Json;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

/** Anthropic 上游适配器（直连 Claude）。 */
@Component
public class AnthropicAdapter implements UpstreamAdapter {
    private static final ObjectMapper M = Json.mapper();

    @Override public String protocol() { return "anthropic"; }

    @Override
    public void applyAuth(HttpHeaders h, ChannelKey key) {
        h.set("x-api-key", key.getApiKey());
        h.set("anthropic-version", "2023-06-01");
    }

    @Override
    public String buildUrl(Channel channel, String upstreamModel, boolean stream) {
        String base = channel.getBaseUrl().replaceAll("/+$", "");
        if (base.endsWith("/v1/messages")) return base;
        if (base.endsWith("/v1")) return base + "/messages";
        return base + "/v1/messages";
    }

    @Override
    public String buildBody(UnifiedRequest req, String upstreamModel) {
        ObjectNode b = M.createObjectNode();
        b.put("model", upstreamModel);
        if (req.getMaxTokens() != null) b.put("max_tokens", req.getMaxTokens()); else b.put("max_tokens", 4096);
        if (req.getTemperature() != null) b.put("temperature", req.getTemperature());
        if (req.getTopP() != null) b.put("top_p", req.getTopP());
        if (req.getStream() != null) b.put("stream", req.getStream());

        if (req.getMessages() != null) {
            List<UnifiedMessage> msgs = req.getMessages();
            // 抽取 system
            StringBuilder sys = new StringBuilder();
            ArrayNode arr = b.putArray("messages");
            for (UnifiedMessage m : msgs) {
                if ("system".equals(m.getRole())) { if (sys.length() > 0) sys.append("\n"); sys.append(m.getText()); continue; }
                ObjectNode mo = arr.addObject();
                mo.put("role", "tool".equals(m.getRole()) ? "user" : m.getRole());
                if ("tool".equals(m.getRole())) {
                    ArrayNode content = mo.putArray("content");
                    ObjectNode tr = content.addObject();
                    tr.put("type", "tool_result");
                    tr.put("tool_use_id", m.getToolCallId());
                    tr.put("content", m.getText() == null ? "" : m.getText());
                } else if (m.getToolCalls() != null && !m.getToolCalls().isEmpty()) {
                    ArrayNode content = mo.putArray("content");
                    if (m.getText() != null && !m.getText().isEmpty()) {
                        ObjectNode tx = content.addObject();
                        tx.put("type", "text"); tx.put("text", m.getText());
                    }
                    for (UnifiedToolCall tc : m.getToolCalls()) {
                        ObjectNode tu = content.addObject();
                        tu.put("type", "tool_use");
                        tu.put("id", tc.getId());
                        tu.put("name", tc.getName());
                        tu.set("input", tc.getArguments() == null ? M.createObjectNode() : Json.parse(tc.getArguments()));
                    }
                } else {
                    mo.put("content", m.getText() == null ? "" : m.getText());
                }
            }
            if (sys.length() > 0) b.put("system", sys.toString());
        }
        if (req.getTools() != null && !req.getTools().isEmpty()) {
            ArrayNode tools = b.putArray("tools");
            for (UnifiedTool t : req.getTools()) {
                ObjectNode to = tools.addObject();
                to.put("name", t.getName());
                if (t.getDescription() != null) to.put("description", t.getDescription());
                to.set("input_schema", t.getParameters() == null ? M.createObjectNode() : t.getParameters());
            }
        }
        return b.toString();
    }

    @Override
    public UnifiedResponse parseResponse(String json, String model) {
        JsonNode root = Json.parse(json);
        UnifiedResponse r = new UnifiedResponse();
        if (root == null) return r;
        r.setId(root.path("id").asText(null));
        r.setModel(root.hasNonNull("model") ? root.get("model").asText() : model);
        r.setCreated(System.currentTimeMillis() / 1000);
        UnifiedChoice c = new UnifiedChoice();
        c.setIndex(0);
        String stop = root.path("stop_reason").asText("end_turn");
        c.setFinishReason(switch (stop) {
            case "tool_use" -> "tool_calls";
            case "max_tokens" -> "length";
            default -> "stop";
        });
        UnifiedMessage um = UnifiedMessage.of("assistant", "");
        StringBuilder text = new StringBuilder();
        List<UnifiedToolCall> tcs = new ArrayList<>();
        JsonNode content = root.get("content");
        if (content != null && content.isArray()) for (JsonNode part : content) {
            if ("text".equals(part.path("type").asText())) text.append(part.path("text").asText());
            else if ("tool_use".equals(part.path("type").asText())) {
                UnifiedToolCall tc = new UnifiedToolCall();
                tc.setId(part.path("id").asText(null));
                tc.setName(part.path("name").asText(null));
                tc.setArguments(part.get("input") == null ? "{}" : part.get("input").toString());
                tcs.add(tc);
            }
        }
        um.setText(text.toString());
        if (!tcs.isEmpty()) um.setToolCalls(tcs);
        c.setMessage(um);
        r.setChoices(List.of(c));
        JsonNode u = root.get("usage");
        if (u != null) r.setUsage(Usage.of(u.path("input_tokens").asInt(), u.path("output_tokens").asInt()));
        return r;
    }

    @Override
    public Flux<StreamChunk> parseStream(Flux<String> lines, String model) {
        return ReactorUtil.mapNotNull(lines, line -> {
            String s = line.trim();
            if (s.isEmpty()) return null;
            // WebClient 对 SSE 会自动剥离 data: 前缀；两种情况都兼容
            String data = s;
            int idx = s.indexOf("data:");
            if (idx >= 0) data = s.substring(idx + 5).trim();
            if (data.isEmpty()) return null;
            if ("[DONE]".equals(data)) return StreamChunk.done();
            JsonNode node;
            try { node = M.readTree(data); } catch (Exception e) { return null; }
            String type = node.path("type").asText("");
            StreamChunk c = new StreamChunk();
            c.setRaw(data);
            c.setModel(model);
            if (node.hasNonNull("message") && node.get("message").hasNonNull("id"))
                c.setId(node.get("message").get("id").asText());
            switch (type) {
                case "message_start" -> { if (node.hasNonNull("message")) c.setId(node.get("message").path("id").asText(null)); }
                case "content_block_delta" -> {
                    JsonNode delta = node.path("delta");
                    if ("text_delta".equals(delta.path("type").asText())) c.setDeltaText(delta.path("text").asText());
                    else if ("input_json_delta".equals(delta.path("type").asText())) {
                        UnifiedToolCall tc = new UnifiedToolCall();
                        tc.setArguments(delta.path("partial_json").asText());
                        c.setDeltaToolCalls(List.of(tc));
                    }
                }
                case "message_delta" -> {
                    if (node.hasNonNull("delta") && node.get("delta").hasNonNull("stop_reason")) {
                        String sr = node.get("delta").get("stop_reason").asText();
                        c.setFinishReason(switch (sr) { case "tool_use" -> "tool_calls"; case "max_tokens" -> "length"; default -> "stop"; });
                    }
                    if (node.hasNonNull("usage"))
                        c.setUsage(Usage.of(node.get("usage").path("input_tokens").asInt(), node.get("usage").path("output_tokens").asInt()));
                }
                case "message_stop" -> c.setDone(true);
                default -> {}
            }
            return c;
        });
    }
}
