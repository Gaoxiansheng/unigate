package io.unigate.upstream;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

import io.unigate.config.AppProperties;
import io.unigate.model.entity.Channel;
import io.unigate.model.entity.ChannelKey;
import io.unigate.model.unified.*;
import io.unigate.util.Json;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** 上游适配器：把统一请求编码为上游格式并解析响应/流式。 */
public interface UpstreamAdapter {
    String protocol();

    /** 构造完整请求 URL */
    String buildUrl(Channel channel, String upstreamModel, boolean stream);

    /** 构造请求体 JSON 字符串 */
    String buildBody(UnifiedRequest req, String upstreamModel);

    /** 解析非流式响应 */
    UnifiedResponse parseResponse(String json, String model);

    /** 解析上游 SSE 行为统一流式块 */
    Flux<StreamChunk> parseStream(Flux<String> lines, String model);

    /** 默认执行非流式请求 */
    default Mono<UnifiedResponse> call(WebClientHolder holder, Channel channel, ChannelKey key,
                                        UnifiedRequest req, String upstreamModel, AppProperties props) {
        String url = buildUrl(channel, upstreamModel, false);
        String body = buildBody(req, upstreamModel);
        return holder.client().post().uri(url)
                .headers(h -> {
                    applyAuth(h, key);
                    if (channel.getExtraHeaders() != null)
                        channel.getExtraHeaders().forEach(h::set);
                })
                .header("Content-Type", "application/json")
                .bodyValue(body)
                .retrieve()
                .bodyToMono(String.class)
                .timeout(Duration.ofSeconds(props.getUpstream().getResponseTimeoutSeconds()))
                .map(j -> parseResponse(j, upstreamModel));
    }

    /** 默认执行流式请求：按行读取 SSE data */
    default Flux<StreamChunk> stream(WebClientHolder holder, Channel channel, ChannelKey key,
                                      UnifiedRequest req, String upstreamModel, AppProperties props) {
        String url = buildUrl(channel, upstreamModel, true);
        String body = buildBody(req, upstreamModel);
        Flux<String> lines = holder.client().post().uri(url)
                .headers(h -> {
                    applyAuth(h, key);
                    if (channel.getExtraHeaders() != null)
                        channel.getExtraHeaders().forEach(h::set);
                })
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .bodyValue(body)
                .retrieve()
                .bodyToFlux(String.class);
        return parseStream(lines, upstreamModel);
    }

    /** 注入鉴权头，由具体适配器覆盖 */
    void applyAuth(org.springframework.http.HttpHeaders headers, ChannelKey key);
}
