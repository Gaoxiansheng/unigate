package io.unigate.protocol;

import com.fasterxml.jackson.databind.JsonNode;

import io.unigate.model.unified.UnifiedRequest;
import io.unigate.model.unified.UnifiedResponse;
import io.unigate.model.unified.StreamChunk;

/** 下游协议编解码器：把各协议请求解码为统一模型，把统一响应/流式块编码回该协议。 */
public interface ProtocolCodec {
    /** 协议标识 */
    String name();

    /** JSON 请求体 -> 统一请求 */
    UnifiedRequest decodeRequest(JsonNode body);

    /** 统一非流式响应 -> 该协议的响应 JSON 节点 */
    JsonNode encodeResponse(UnifiedResponse resp);

    /** 统一流式块 -> 该协议 SSE 的 data 字符串（[DONE] 返回 "data: [DONE]\n\n"） */
    String encodeStreamChunk(StreamChunk chunk);
}
