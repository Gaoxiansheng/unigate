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

    /**
     * 将 Responses API 的 tools 规范化为 Chat Completions 格式。
     *
     * Codex 下发的是 Responses 格式：{"type":"function","name":"x","description":"...","parameters":{...}}
     * 即 name/description/parameters 在顶层；而下游 parseOpenAITools 期望 Chat 格式：
     * {"type":"function","function":{"name":"x","description":"...","parameters":{...}}}。
     * 若不转换，解析出的 tool.name 为 null，转发给上游会报 400 "only function tools are supported"，
     * 导致 Codex 每次带 tools 的请求都失败、页面无内容显示。
     *
     * 向后兼容：已是 Chat 格式（含 function 对象）或非 function 工具原样保留。
     */
    private JsonNode normalizeTools(JsonNode tools) {
        if (tools == null || !tools.isArray()) return tools;
        ArrayNode out = M.createArrayNode();
        for (JsonNode t : tools) {
            if (!t.isObject()) { out.add(t); continue; }
            String type = t.path("type").asText("function");
            // 非 function 工具（如 web_search）原样保留，parseOpenAITools 会自行跳过
            if (!"function".equals(type)) { out.add(t); continue; }
            // 已是 Chat 格式（含 function 对象）→ 原样保留，避免重复包裹
            if (t.has("function") && t.get("function").isObject()) { out.add(t); continue; }
            // Responses 格式：顶层 name/description/parameters → 包裹进 function
            ObjectNode chat = M.createObjectNode();
            chat.put("type", "function");
            ObjectNode fn = M.createObjectNode();
            if (t.hasNonNull("name")) fn.set("name", t.get("name"));
            if (t.hasNonNull("description")) fn.set("description", t.get("description"));
            if (t.has("parameters")) fn.set("parameters", t.get("parameters"));
            chat.set("function", fn);
            out.add(chat);
        }
        return out;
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

    /** 由 response id 派生稳定的 item_id，保证 added/done 前后一致。 */
    private static String itemId(String responseId) {
        if (responseId == null || responseId.isEmpty()) responseId = "resp_" + java.util.UUID.randomUUID().toString().replace("-", "");
        return responseId.startsWith("msg_") ? responseId : "msg_" + responseId.replace("resp_", "");
    }

    private static String sse(ObjectNode node) { return "data: " + node + "\n\n"; }

    /**
     * 流开始前置事件。Codex 严格遵循 Responses 事件生命周期：
     * 必须先注册 output_item / content_part，之后的 output_text.delta 才会被挂到活动项上，
     * 否则报 "OutputTextDelta without active item" 并丢弃所有文本（页面空白）。
     */
    @Override
    public String encodeStreamStart(String id, String model) {
        if (id == null || id.isEmpty()) id = "resp_" + java.util.UUID.randomUUID().toString().replace("-", "");
        StringBuilder sb = new StringBuilder();

        // response.created
        ObjectNode created = M.createObjectNode();
        created.put("type", "response.created");
        ObjectNode resp = M.createObjectNode();
        resp.put("id", id);
        resp.put("object", "response");
        resp.put("status", "in_progress");
        if (model != null) resp.put("model", model);
        resp.set("output", M.createArrayNode());
        created.set("response", resp);
        sb.append(sse(created));

        // response.in_progress
        ObjectNode prog = M.createObjectNode();
        prog.put("type", "response.in_progress");
        ObjectNode resp2 = M.createObjectNode();
        resp2.put("id", id);
        resp2.put("object", "response");
        resp2.put("status", "in_progress");
        if (model != null) resp2.put("model", model);
        prog.set("response", resp2);
        sb.append(sse(prog));

        String iid = itemId(id);
        // response.output_item.added (message)
        ObjectNode itemAdded = M.createObjectNode();
        itemAdded.put("type", "response.output_item.added");
        itemAdded.put("output_index", 0);
        ObjectNode item = M.createObjectNode();
        item.put("type", "message");
        item.put("id", iid);
        item.put("role", "assistant");
        item.put("status", "in_progress");
        item.set("content", M.createArrayNode());
        itemAdded.set("item", item);
        sb.append(sse(itemAdded));

        // response.content_part.added (output_text)
        ObjectNode partAdded = M.createObjectNode();
        partAdded.put("type", "response.content_part.added");
        partAdded.put("item_id", iid);
        partAdded.put("output_index", 0);
        partAdded.put("content_index", 0);
        ObjectNode part = M.createObjectNode();
        part.put("type", "output_text");
        part.put("text", "");
        part.set("annotations", M.createArrayNode());
        partAdded.set("part", part);
        sb.append(sse(partAdded));
        return sb.toString();
    }

    /**
     * 流结束前置事件：关闭 content_part / output_item。
     * Codex 从 output_item.done 里的完整 item 持久化历史，缺失会导致 turn 无消息输出。
     */
    @Override
    public String encodeStreamEnd(String id, String model, String fullText) {
        if (id == null || id.isEmpty()) id = "resp_" + java.util.UUID.randomUUID().toString().replace("-", "");
        String text = fullText != null ? fullText : "";
        String iid = itemId(id);
        StringBuilder sb = new StringBuilder();

        // response.output_text.done
        ObjectNode textDone = M.createObjectNode();
        textDone.put("type", "response.output_text.done");
        textDone.put("item_id", iid);
        textDone.put("output_index", 0);
        textDone.put("content_index", 0);
        textDone.put("text", text);
        sb.append(sse(textDone));

        // response.content_part.done
        ObjectNode partDone = M.createObjectNode();
        partDone.put("type", "response.content_part.done");
        partDone.put("item_id", iid);
        partDone.put("output_index", 0);
        partDone.put("content_index", 0);
        ObjectNode part = M.createObjectNode();
        part.put("type", "output_text");
        part.put("text", text);
        part.set("annotations", M.createArrayNode());
        partDone.set("part", part);
        sb.append(sse(partDone));

        // response.output_item.done (message) —— Codex 据此持久化 assistant 消息
        ObjectNode itemDone = M.createObjectNode();
        itemDone.put("type", "response.output_item.done");
        itemDone.put("output_index", 0);
        ObjectNode item = M.createObjectNode();
        item.put("type", "message");
        item.put("id", iid);
        item.put("role", "assistant");
        item.put("status", "completed");
        ArrayNode content = item.putArray("content");
        ObjectNode c = content.addObject();
        c.put("type", "output_text");
        c.put("text", text);
        c.set("annotations", M.createArrayNode());
        itemDone.set("item", item);
        sb.append(sse(itemDone));
        return sb.toString();
    }

    @Override
    public String encodeStreamChunk(StreamChunk chunk) {
        if (chunk.isDone()) {
            // Codex 解析 response.completed 时要求携带 response 对象，且 response.id 必填；
            // 空壳 {"type":"response.completed"} 会被判定为 "stream closed before response.completed" 断流。
            ObjectNode response = M.createObjectNode();
            String id = chunk.getId();
            if (id == null || id.isEmpty()) {
                id = "resp_" + java.util.UUID.randomUUID().toString().replace("-", "");
            }
            response.put("id", id);
            response.put("object", "response");
            response.put("status", "completed");
            if (chunk.getModel() != null) response.put("model", chunk.getModel());

            // 把流中累积的完整文本回填到 output，便于客户端拿到完整消息体。
            // item id 与 output_item.done 保持一致。
            ArrayNode output = response.putArray("output");
            String fullText = chunk.getDeltaText();
            if (fullText != null && !fullText.isEmpty()) {
                ObjectNode msg = output.addObject();
                msg.put("type", "message");
                msg.put("id", itemId(id));
                msg.put("role", "assistant");
                msg.put("status", "completed");
                ArrayNode content = msg.putArray("content");
                ObjectNode part = content.addObject();
                part.put("type", "output_text");
                part.put("text", fullText);
                part.set("annotations", M.createArrayNode());
            }

            // usage 必须使用 Responses API 字段名（input/output/total_tokens）且三者齐全，
            // 否则 Codex 反序列化 ResponseCompleted 失败，同样会当成断流。
            if (chunk.getUsage() != null) {
                ObjectNode u = response.putObject("usage");
                u.put("input_tokens", chunk.getUsage().getPromptTokens());
                u.put("output_tokens", chunk.getUsage().getCompletionTokens());
                u.put("total_tokens", chunk.getUsage().getTotalTokens());
            }

            ObjectNode root = M.createObjectNode();
            root.put("type", "response.completed");
            root.set("response", response);
            return "data: " + root + "\n\n";
        }
        ObjectNode d = M.createObjectNode();
        d.put("type", "response.output_text.delta");
        d.put("item_id", itemId(chunk.getId()));
        d.put("output_index", 0);
        d.put("content_index", 0);
        d.put("delta", chunk.getDeltaText() != null ? chunk.getDeltaText() : "");
        return "data: " + d + "\n\n";
    }
}
