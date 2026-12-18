package io.unigate.controller;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;

import io.unigate.model.entity.ApiKey;
import io.unigate.model.entity.Channel;
import io.unigate.repository.ChannelRepository;
import io.unigate.security.ApiKeyAuthFilter;
import io.unigate.service.ProxyService;
import io.unigate.util.Json;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/** 数据面端点：三种下游协议 + 模型列表 + 健康检查。 */
@RestController
@RequiredArgsConstructor
public class DataPlaneController {
    private final ProxyService proxy;
    private final ChannelRepository channelRepo;

    @PostMapping("/v1/chat/completions")
    public void chatCompletion(@RequestBody JsonNode body, HttpServletRequest req, HttpServletResponse resp) throws IOException {
        handle(body, req, resp, "openai");
    }

    @PostMapping("/v1/messages")
    public void messages(@RequestBody JsonNode body, HttpServletRequest req, HttpServletResponse resp) throws IOException {
        handle(body, req, resp, "anthropic");
    }

    @PostMapping("/v1/responses")
    public void responses(@RequestBody JsonNode body, HttpServletRequest req, HttpServletResponse resp) throws IOException {
        handle(body, req, resp, "responses");
    }

    /**
     * 统一处理：流式直接写 SSE 字节流（绕过消息转换器），非流式输出 JSON。
     */
    private void handle(JsonNode body, HttpServletRequest req, HttpServletResponse resp, String protocol) throws IOException {
        ApiKey key = (ApiKey) req.getAttribute(ApiKeyAuthFilter.ATTR_KEY);
        boolean stream = body.hasNonNull("stream") && body.get("stream").asBoolean();
        if (stream) {
            resp.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
            resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
            resp.setHeader("Cache-Control", "no-cache");
            resp.setHeader("X-Accel-Buffering", "no");
            OutputStream out = resp.getOutputStream();
            try {
                proxy.stream(body, protocol, key)
                        .doOnNext(data -> write(out, data))
                        .blockLast();
            } catch (Exception e) {
                write(out, "data: {\"error\":{\"message\":" + Json.str(String.valueOf(e.getMessage())) + "}}\n\n");
            }
            write(out, "data: [DONE]\n\n");
            out.flush();
        } else {
            JsonNode result = proxy.chat(body, protocol, key);
            resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
            resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
            resp.getWriter().write(result.toString());
        }
    }

    private void write(OutputStream out, String data) {
        try {
            out.write(data.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            throw new RuntimeException("写出 SSE 失败", e);
        }
    }

    @GetMapping("/v1/models")
    public ResponseEntity<Object> models() {
        List<Map<String, Object>> data = new ArrayList<>();
        for (Channel c : channelRepo.findAllEnabled()) {
            if (c.getModels() == null) continue;
            for (String m : c.getModels()) {
                data.add(Map.of("id", m, "object", "model", "owned_by", c.getName()));
            }
        }
        if (data.isEmpty()) data.add(Map.of("id", "default", "object", "model", "owned_by", "unigate"));
        return ResponseEntity.ok(Map.of("object", "list", "data", data));
    }

    @GetMapping("/health")
    public ResponseEntity<Object> health() {
        return ResponseEntity.ok(Map.of("status", "ok", "service", "unigate"));
    }
}
