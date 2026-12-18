package io.unigate.model.unified;

import java.util.List;

import lombok.Data;

/** 统一非流式响应。 */
@Data
public class UnifiedResponse {
    private String id;
    private String model;
    private long created;
    private List<UnifiedChoice> choices;
    private Usage usage;
}
