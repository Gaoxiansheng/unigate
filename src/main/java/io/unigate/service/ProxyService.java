package io.unigate.service;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;

import io.unigate.audit.AuditEngine;
import io.unigate.audit.AuditResult;
import io.unigate.common.ApiException;
import io.unigate.config.AppProperties;
import io.unigate.dispatch.Dispatcher;
import io.unigate.model.entity.ApiKey;
import io.unigate.model.entity.Channel;
import io.unigate.model.entity.RequestLog;
import io.unigate.model.unified.*;
import io.unigate.protocol.ProtocolCodec;
import io.unigate.protocol.ProtocolRegistry;
import io.unigate.repository.ApiKeyRepository;
import io.unigate.repository.RequestLogRepository;
import io.unigate.upstream.AdapterRegistry;
import io.unigate.upstream.UpstreamAdapter;
import io.unigate.upstream.WebClientHolder;
import io.unigate.util.Json;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** 代理编排：协议解码 -> 安全审计 -> 智能调度 -> 上游适配 -> 响应编码 -> 审计落库。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProxyService {
    private final ProtocolRegistry protocols;
    private final AdapterRegistry adapters;
    private final Dispatcher dispatcher;
    private final AuditEngine auditEngine;
    private final RequestLogRepository logRepo;
    private final ApiKeyRepository keyRepo;
    private final WebClientHolder webClients;
    private final AppProperties props;

    /** 非流式调用，带失败切换。 */
    public JsonNode chat(JsonNode body, String protocol, ApiKey apiKey) {
        long start = System.currentTimeMillis();
        String trace = UUID.randomUUID().toString();
        ProtocolCodec codec = protocols.get(protocol);
        UnifiedRequest req = codec.decodeRequest(body);
        String requestJson = Json.str(body);

        AuditResult ar = auditEngine.audit(auditText(req));
        if (ar.isBlocked()) {
            saveLog(trace, apiKey, null, req, 403, System.currentTimeMillis() - start, ar, requestJson, null, "请求被安全策略阻断");
            throw ApiException.forbidden("请求被安全策略阻断: " + ar.getHits().get(0).getName());
        }
        // redact 策略：改写消息文本
        if ("redact".equals(ar.getDecision()) && ar.getRedacted() != null) {
            applyRedaction(req, ar);
        }

        Set<String> failed = new HashSet<>();
        Exception lastErr = null;
        int attempts = Math.max(1, props.getMaxAttempts());
        for (int i = 0; i < attempts; i++) {
            List<Channel> candidates = dispatcher.candidates(req.getModel(), failed);
            if (candidates.isEmpty()) break;
            // 每次尝试在候选里按优先级选一个（同优先级内首个）
            Channel ch = candidates.get(0);
            try {
                UpstreamAdapter adapter = adapters.get(ch.getProtocol());
                var plan = dispatcher.plan(ch, req.getModel());
                UnifiedResponse resp = adapter.call(webClients, ch, plan.getKey(), req, plan.getUpstreamModel(), props).block();
                if (resp == null) throw new IllegalStateException("上游返回空响应");
                keyRepo.incrementUsed(apiKey.getId());
                saveLog(trace, apiKey, ch, req, 200, System.currentTimeMillis() - start, ar, requestJson, Json.str(codec.encodeResponse(resp)), null);
                if ("warn".equals(ar.getDecision())) {
                    log.warn("[{}] 审计警告: {} 条命中", trace, ar.getHits().size());
                }
                return codec.encodeResponse(resp);
            } catch (Exception e) {
                lastErr = e;
                failed.add(ch.getId());
                log.warn("[{}] 渠道「{}」调用失败({}/{}): {}", trace, ch.getName(), i + 1, attempts, e.getMessage());
            }
        }
        String errMsg = lastErr == null ? "无可用渠道" : lastErr.getMessage();
        saveLog(trace, apiKey, null, req, 502, System.currentTimeMillis() - start, ar, requestJson, null, errMsg);
        throw ApiException.badGateway("所有渠道均不可用: " + errMsg);
    }

    /** 流式调用：返回下游协议 SSE 字符串流，支持失败切换。 */
    public Flux<String> stream(JsonNode body, String protocol, ApiKey apiKey) {
        String trace = UUID.randomUUID().toString();
        long start = System.currentTimeMillis();
        ProtocolCodec codec = protocols.get(protocol);
        UnifiedRequest req = codec.decodeRequest(body);
        String requestJson = Json.str(body);

        AuditResult ar = auditEngine.audit(auditText(req));
        if (ar.isBlocked()) {
            saveLog(trace, apiKey, null, req, 403, 0, ar, requestJson, null, "请求被安全策略阻断");
            return Flux.error(ApiException.forbidden("请求被安全策略阻断"));
        }
        if ("redact".equals(ar.getDecision()) && ar.getRedacted() != null) applyRedaction(req, ar);

        List<Channel> candidates = dispatcher.candidates(req.getModel(), Set.of());
        if (candidates.isEmpty()) {
            saveLog(trace, apiKey, null, req, 502, 0, ar, requestJson, null, "无可用渠道");
            return Flux.error(ApiException.badGateway("无可用渠道支持模型: " + req.getModel()));
        }

        StringBuilder collected = new StringBuilder();
        AtomicCounter tokenCounter = new AtomicCounter();

        Flux<String> flow = Flux.defer(() -> tryStream(candidates, 0, req, codec, trace, collected, tokenCounter));
        return flow.doOnComplete(() -> {
                    keyRepo.incrementUsed(apiKey.getId());
                    saveLog(trace, apiKey, null, req, 200, System.currentTimeMillis() - start, ar,
                            requestJson, collected.toString(), null);
                })
                .doOnError(e -> saveLog(trace, apiKey, null, req, 502, System.currentTimeMillis() - start,
                        ar, requestJson, collected.toString(), e.getMessage()));
    }

    /** 递归尝试候选渠道：首个产出数据后若失败则不切换（避免重复输出），仅在连接阶段失败时切换。 */
    private Flux<String> tryStream(List<Channel> candidates, int idx, UnifiedRequest req,
                                   ProtocolCodec codec, String trace, StringBuilder collected, AtomicCounter counter) {
        if (idx >= candidates.size()) {
            return Flux.error(ApiException.badGateway("所有渠道流式调用均失败"));
        }
        Channel ch = candidates.get(idx);
        if (props.isStreamFailover() && idx < props.getMaxAttempts()) {
            return Flux.defer(() -> streamOne(ch, req, codec, collected, counter))
                    .onErrorResume(e -> {
                        log.warn("[{}] 流式渠道「{}」连接失败，切换下一个: {}", trace, ch.getName(), e.getMessage());
                        return tryStream(candidates, idx + 1, req, codec, trace, collected, counter);
                    });
        }
        return streamOne(ch, req, codec, collected, counter);
    }

    private Flux<String> streamOne(Channel ch, UnifiedRequest req, ProtocolCodec codec,
                                   StringBuilder collected, AtomicCounter counter) {
        UpstreamAdapter adapter = adapters.get(ch.getProtocol());
        var plan = dispatcher.plan(ch, req.getModel());
        // 捕获上游流的响应元数据，供末尾 done 事件构造完整的 response.completed（responses 协议必需）。
        String[] respId = new String[1];
        String[] respModel = new String[1];
        Usage[] respUsage = new Usage[1];
        boolean[] started = new boolean[1];
        return adapter.stream(webClients, ch, plan.getKey(), req, plan.getUpstreamModel(), props)
                .takeUntil(StreamChunk::isDone)
                .doOnNext(chunk -> {
                    if (chunk.isDone()) return;
                    if (chunk.getId() != null) respId[0] = chunk.getId();
                    if (chunk.getModel() != null) respModel[0] = chunk.getModel();
                    if (chunk.getUsage() != null) respUsage[0] = chunk.getUsage();
                })
                .<String>handle((chunk, sink) -> {
                    if (chunk.isDone()) return;
                    // 首个数据块之前先发协议特有的前置事件（responses: created/added/content_part.added）。
                    // 注意 sink.next 每个 chunk 只能调用一次，必须把前置事件与本块 delta 拼成一个字符串。
                    StringBuilder frame = new StringBuilder();
                    if (!started[0]) {
                        started[0] = true;
                        String start = codec.encodeStreamStart(
                                chunk.getId() != null ? chunk.getId() : respId[0],
                                chunk.getModel() != null ? chunk.getModel() : respModel[0]);
                        if (start != null && !start.isEmpty()) frame.append(start);
                    }
                    if (chunk.getDeltaText() != null) collected.append(chunk.getDeltaText());
                    frame.append(codec.encodeStreamChunk(chunk));
                    sink.next(frame.toString());
                })
                .concatWith(Flux.defer(() -> {
                    String fullText = collected.length() > 0 ? collected.toString() : null;
                    StreamChunk done = StreamChunk.done();
                    done.setId(respId[0]);
                    done.setModel(respModel[0]);
                    done.setUsage(respUsage[0]);
                    // responses 协议需要完整文本回填 output；其他协议的 done 分支会忽略该字段。
                    done.setDeltaText(fullText);
                    // 流末尾先发 item 生命周期结束事件（responses: output_text.done/content_part.done/output_item.done），
                    // Codex 依赖 output_item.done 持久化 assistant 消息。
                    // 若整条流没有任何数据块（started=false），补发前置事件以保证事件序列完整。
                    String tail = "";
                    String end = codec.encodeStreamEnd(respId[0], respModel[0], fullText);
                    if (!started[0]) {
                        String start = codec.encodeStreamStart(respId[0], respModel[0]);
                        if (start != null && !start.isEmpty()) tail += start;
                    }
                    if (end != null && !end.isEmpty()) tail += end;
                    String terminal = codec.encodeStreamChunk(done);
                    return Flux.just(tail + terminal);
                }));
    }

    /** 汇总消息文本用于审计。 */
    private String auditText(UnifiedRequest req) {
        StringBuilder sb = new StringBuilder();
        if (req.getMessages() != null) for (UnifiedMessage m : req.getMessages()) sb.append(m.getText()).append("\n");
        if (req.getTools() != null) for (UnifiedTool t : req.getTools()) {
            if (t.getDescription() != null) sb.append(t.getDescription()).append("\n");
            if (t.getParameters() != null) sb.append(t.getParameters().toString()).append("\n");
        }
        return sb.toString();
    }

    /** 将脱敏文本写回用户消息（简化：覆盖第一条 user 消息文本）。 */
    private void applyRedaction(UnifiedRequest req, AuditResult ar) {
        if (req.getMessages() == null || ar.getRedacted() == null) return;
        for (UnifiedMessage m : req.getMessages()) {
            if ("user".equals(m.getRole())) { m.setText(ar.getRedacted()); break; }
        }
        log.info("已对请求执行脱敏处理");
    }

    private void saveLog(String trace, ApiKey apiKey, Channel ch, UnifiedRequest req, int status,
                         long latency, AuditResult ar, String reqBody, String respBody, String error) {
        try {
            RequestLog l = new RequestLog();
            l.setId(UUID.randomUUID().toString());
            l.setTraceId(trace);
            l.setApiKeyId(apiKey == null ? null : apiKey.getId());
            l.setChannelId(ch == null ? null : ch.getId());
            l.setProtocol(req.getSourceProtocol());
            l.setModel(req.getModel());
            l.setStatus(status);
            l.setLatencyMs(latency);
            if (respBody != null) {
                try {
                    JsonNode n = Json.parse(respBody);
                    if (n != null && n.has("usage")) {
                        l.setPromptTokens(n.path("usage").path("prompt_tokens").asInt());
                        l.setCompletionTokens(n.path("usage").path("completion_tokens").asInt());
                    }
                } catch (Exception ignore) {}
            }
            l.setRiskLevel(ar.getLevel());
            l.setRiskDetail(Json.str(ar.getHits()));
            l.setRequestBody(reqBody);
            l.setResponseBody(respBody);
            l.setError(error);
            logRepo.save(l);
        } catch (Exception e) {
            log.error("审计日志落库失败", e);
        }
    }

    private static class AtomicCounter {
        volatile int value;
    }
}
