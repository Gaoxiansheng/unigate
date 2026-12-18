package io.unigate.model.unified;

import lombok.Data;

/** 统一工具调用。 */
@Data
public class UnifiedToolCall {
    private String id;
    private String name;
    /** arguments 的 JSON 字符串 */
    private String arguments;
    private String type = "function";
}
