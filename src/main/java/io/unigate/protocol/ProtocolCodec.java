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

    /**
     * 流式开始钩子：返回该协议在流首个数据块之前需要先发送的事件（可为空字符串）。
     * 默认空实现，不影响 chat/anthropic/gemini 等协议；Responses 协议用它发
     * response.created / output_item.added / content_part.added 等前置事件。
     *
     * @param id    上游响应的 id（可能为空）
     * @param model 上游模型名（可能为空）
     */
    default String encodeStreamStart(String id, String model) { return ""; }

    /**
     * 流式结束钩子：返回该协议在流末尾、终止事件之前需要先发送的事件（可为空字符串）。
     * 默认空实现；Responses 协议用它发 output_text.done / content_part.done / output_item.done，
     * Codex 依赖 output_item.done 来持久化 assistant 消息（缺失会导致页面不显示内容）。
     *
     * @param id        上游响应的 id（可能为空）
     * @param model     上游模型名（可能为空）
     * @param fullText  流中累积的完整文本
     */
    default String encodeStreamEnd(String id, String model, String fullText) { return ""; }
}
