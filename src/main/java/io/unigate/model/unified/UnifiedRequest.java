package io.unigate.model.unified;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.Data;

/** 统一请求：所有下游协议解码到此模型，所有上游从此模型编码。 */
@Data
public class UnifiedRequest {
    private String model;
    private List<UnifiedMessage> messages;
    private Double temperature;
    private Double topP;
    private Integer maxTokens;
    private Boolean stream;
    private List<UnifiedTool> tools;
    /** "auto" / "none" / "required" / 具体工具名 */
    private JsonNode toolChoice;
    private String user;
    private JsonNode responseFormat;
    /** 透传的额外字段（如 reasoning_effort） */
    private JsonNode extra;
    /** 下游来源协议 */
    private String sourceProtocol;
}
