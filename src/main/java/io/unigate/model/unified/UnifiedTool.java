package io.unigate.model.unified;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.Data;

/** 统一工具定义。 */
@Data
public class UnifiedTool {
    private String type = "function";
    private String name;
    private String description;
    /** 参数 JSON Schema */
    private JsonNode parameters;
}
