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
import io.unigate.protocol.MessageParser;
import io.unigate.util.Json;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

/** OpenAI 兼容上游适配器：OpenAI / DeepSeek / 智谱 / Moonshot / 通义 / 豆包 / Ollama / 自定义。 */
@Component
public class OpenAICompatibleAdapter implements UpstreamAdapter {
    private static final ObjectMapper M = Json.mapper();

    @Override public String protocol() { return "openai"; }

    @Override
    public void applyAuth(HttpHeaders h, ChannelKey key) {
        h.setBearerAuth(key.getApiKey());
    }

    @Override
    public String buildUrl(Channel channel, String upstreamModel, boolean stream) {
        String base = channel.getBaseUrl().replaceAll("/+$", "");
        if (base.endsWith("/chat/completions")) return base;
        if (base.endsWith("/v1")) return base + "/chat/completions";
        return base + "/v1/chat/completions";
    }

    @Override
    public String buildBody(UnifiedRequest req, String upstreamModel) {
        ObjectNode b = M.createObjectNode();
        b.put("model", upstreamModel);
        ArrayNode msgs = b.putArray("messages");
        if (req.getMessages() != null) for (UnifiedMessage m : req.getMessages()) {
            ObjectNode mo = msgs.addObject();
            mo.put("role", m.getRole());
            if (m.getContent() != null) mo.set("content", m.getContent());
            else mo.put("content", m.getText() == null ? "" : m.getText());
            if (m.getName() != null) mo.put("name", m.getName());
            if (m.getToolCallId() != null) mo.put("tool_call_id", m.getToolCallId());
            if (m.getToolCalls() != null && !m.getToolCalls().isEmpty()) {
                ArrayNode tcs = mo.putArray("tool_calls");
                for (UnifiedToolCall tc : m.getToolCalls()) {
                    ObjectNode t = tcs.addObject();
                    t.put("id", tc.getId());
                    t.put("type", "function");
                    ObjectNode fn = t.putObject("function");
                    fn.put("name", tc.getName());
                    fn.put("arguments", tc.getArguments());
                }
            }
        }
        if (req.getTemperature() != null) b.put("temperature", req.getTemperature());
        if (req.getTopP() != null) b.put("top_p", req.getTopP());
        if (req.getMaxTokens() != null) b.put("max_tokens", req.getMaxTokens());
        if (req.getStream() != null) b.put("stream", req.getStream());
        if (req.getUser() != null) b.put("user", req.getUser());
        if (req.getTools() != null && !req.getTools().isEmpty()) {
            ArrayNode tools = b.putArray("tools");
            for (UnifiedTool t : req.getTools()) {
                ObjectNode to = tools.addObject();
                to.put("type", "function");
                ObjectNode fn = to.putObject("function");
                fn.put("name", t.getName());
                if (t.getDescription() != null) fn.put("description", t.getDescription());
                if (t.getParameters() != null) fn.set("parameters", t.getParameters());
            }
        }
        if (req.getToolChoice() != null) b.set("tool_choice", req.getToolChoice());
        if (req.getResponseFormat() != null) b.set("response_format", req.getResponseFormat());
        if (req.getExtra() != null) req.getExtra().fields().forEachRemaining(e -> b.set(e.getKey(), e.getValue()));
        return b.toString();
    }

    @Override
    public UnifiedResponse parseResponse(String json, String model) {
        JsonNode root = Json.parse(json);
        UnifiedResponse r = new UnifiedResponse();
        if (root == null) return r;
        r.setId(root.path("id").asText(null));
        r.setModel(root.hasNonNull("model") ? root.get("model").asText() : model);
        r.setCreated(root.hasNonNull("created") ? root.get("created").asLong() : System.currentTimeMillis()/1000);
        List<UnifiedChoice> choices = new ArrayList<>();
        JsonNode cs = root.get("choices");
        if (cs != null && cs.isArray()) for (JsonNode c : cs) {
            UnifiedChoice uc = new UnifiedChoice();
            uc.setIndex(c.path("index").asInt(0));
            uc.setFinishReason(c.hasNonNull("finish_reason") ? c.get("finish_reason").asText() : null);
            JsonNode msg = c.get("message");
            UnifiedMessage um = new UnifiedMessage();
            um.setRole(msg != null ? msg.path("role").asText("assistant") : "assistant");
            um.setText(msg != null ? msg.path("content").asText("") : "");
            if (msg != null && msg.has("tool_calls")) {
                List<UnifiedToolCall> tcs = new ArrayList<>();
                for (JsonNode tc : msg.get("tool_calls")) {
                    UnifiedToolCall x = new UnifiedToolCall();
                    x.setId(tc.path("id").asText(null));
                    JsonNode fn = tc.path("function");
                    x.setName(fn.path("name").asText(null));
                    x.setArguments(fn.path("arguments").asText("{}"));
                    tcs.add(x);
                }
                um.setToolCalls(tcs);
            }
            uc.setMessage(um);
            choices.add(uc);
        }
        r.setChoices(choices);
        JsonNode u = root.get("usage");
        if (u != null) r.setUsage(Usage.of(u.path("prompt_tokens").asInt(), u.path("completion_tokens").asInt()));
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
            StreamChunk c = new StreamChunk();
            c.setRaw(data);
            c.setModel(node.hasNonNull("model") ? node.get("model").asText() : model);
            c.setId(node.hasNonNull("id") ? node.get("id").asText() : null);
            JsonNode cs = node.get("choices");
            if (cs != null && cs.isArray() && !cs.isEmpty()) {
                JsonNode first = cs.get(0);
                JsonNode delta = first.get("delta");
                if (delta != null) {
                    if (delta.hasNonNull("content")) c.setDeltaText(delta.get("content").asText());
                    if (delta.hasNonNull("role")) c.setDeltaRole(delta.get("role").asText());
                    if (delta.has("tool_calls")) {
                        List<UnifiedToolCall> tcs = new ArrayList<>();
                        for (JsonNode tc : delta.get("tool_calls")) {
                            UnifiedToolCall x = new UnifiedToolCall();
                            if (tc.hasNonNull("id")) x.setId(tc.get("id").asText());
                            JsonNode fn = tc.path("function");
                            if (fn.hasNonNull("name")) x.setName(fn.get("name").asText());
                            if (fn.hasNonNull("arguments")) x.setArguments(fn.get("arguments").asText());
                            tcs.add(x);
                        }
                        c.setDeltaToolCalls(tcs);
                    }
                }
                if (first.hasNonNull("finish_reason")) c.setFinishReason(first.get("finish_reason").asText());
            }
            JsonNode u = node.get("usage");
            if (u != null && !u.isNull()) c.setUsage(Usage.of(u.path("prompt_tokens").asInt(), u.path("completion_tokens").asInt()));
            return c;
        });
    }
}
