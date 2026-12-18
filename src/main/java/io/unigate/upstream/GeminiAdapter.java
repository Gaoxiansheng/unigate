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

/** Gemini 上游适配器（generateContent / streamGenerateContent）。 */
@Component
public class GeminiAdapter implements UpstreamAdapter {
    private static final ObjectMapper M = Json.mapper();

    @Override public String protocol() { return "gemini"; }

    @Override
    public void applyAuth(HttpHeaders h, ChannelKey key) {
        h.set("x-goog-api-key", key.getApiKey());
    }

    @Override
    public String buildUrl(Channel channel, String upstreamModel, boolean stream) {
        String base = channel.getBaseUrl().replaceAll("/+$", "");
        String method = stream ? "streamGenerateContent?alt=sse" : "generateContent";
        if (!base.contains("generativelanguage")) {
            if (base.endsWith("/v1beta")) return base + "/models/" + upstreamModel + ":" + method;
            return base + "/v1beta/models/" + upstreamModel + ":" + method;
        }
        return base + "/models/" + upstreamModel + ":" + method;
    }

    @Override
    public String buildBody(UnifiedRequest req, String upstreamModel) {
        ObjectNode b = M.createObjectNode();
        ArrayNode contents = b.putArray("contents");
        if (req.getMessages() != null) for (UnifiedMessage m : req.getMessages()) {
            String role = "model".equals(m.getRole()) || "assistant".equals(m.getRole()) ? "model" : "user";
            ObjectNode c = contents.addObject();
            c.put("role", role);
            ArrayNode parts = c.putArray("parts");
            ObjectNode p = parts.addObject();
            p.put("text", m.getText() == null ? "" : m.getText());
        }
        // system 指令
        if (req.getMessages() != null) {
            StringBuilder sys = new StringBuilder();
            for (UnifiedMessage m : req.getMessages()) if ("system".equals(m.getRole())) sys.append(m.getText()).append("\n");
            if (sys.length() > 0) {
                ObjectNode sc = b.putObject("system_instruction");
                ArrayNode sp = sc.putArray("parts");
                ObjectNode p = sp.addObject();
                p.put("text", sys.toString().trim());
            }
        }
        ObjectNode gen = b.putObject("generationConfig");
        if (req.getTemperature() != null) gen.put("temperature", req.getTemperature());
        if (req.getTopP() != null) gen.put("topP", req.getTopP());
        if (req.getMaxTokens() != null) gen.put("maxOutputTokens", req.getMaxTokens());
        return b.toString();
    }

    @Override
    public UnifiedResponse parseResponse(String json, String model) {
        JsonNode root = Json.parse(json);
        UnifiedResponse r = new UnifiedResponse();
        if (root == null) return r;
        r.setModel(model);
        r.setCreated(System.currentTimeMillis() / 1000);
        StringBuilder text = new StringBuilder();
        JsonNode candidates = root.get("candidates");
        if (candidates != null && candidates.isArray()) for (JsonNode c : candidates) {
            JsonNode parts = c.path("content").path("parts");
            if (parts.isArray()) for (JsonNode p : parts) if (p.hasNonNull("text")) text.append(p.get("text").asText());
        }
        UnifiedChoice uc = new UnifiedChoice();
        uc.setIndex(0);
        uc.setFinishReason("stop");
        uc.setMessage(UnifiedMessage.of("assistant", text.toString()));
        r.setChoices(List.of(uc));
        JsonNode u = root.get("usageMetadata");
        if (u != null) r.setUsage(Usage.of(u.path("promptTokenCount").asInt(), u.path("candidatesTokenCount").asInt()));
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
            JsonNode root;
            try { root = M.readTree(data); } catch (Exception e) { return null; }
            StreamChunk c = new StreamChunk();
            c.setModel(model);
            c.setRaw(data);
            StringBuilder text = new StringBuilder();
            JsonNode candidates = root.get("candidates");
            if (candidates != null && candidates.isArray()) for (JsonNode cand : candidates) {
                JsonNode parts = cand.path("content").path("parts");
                if (parts.isArray()) for (JsonNode p : parts) if (p.hasNonNull("text")) text.append(p.get("text").asText());
                if (cand.hasNonNull("finishReason")) c.setFinishReason("stop");
            }
            if (text.length() > 0) c.setDeltaText(text.toString());
            JsonNode u = root.get("usageMetadata");
            if (u != null && !u.isNull()) c.setUsage(Usage.of(u.path("promptTokenCount").asInt(), u.path("candidatesTokenCount").asInt()));
            return c;
        });
    }
}
