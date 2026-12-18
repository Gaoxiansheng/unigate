package io.unigate.model.entity;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import lombok.Data;

/** 上游渠道配置。protocol: openai / anthropic / gemini。 */
@Data
public class Channel {
    private String id;
    private String name;
    private String protocol;
    private String baseUrl;
    private List<String> models;
    private int priority;
    private int weight;
    private boolean enabled;
    /** 下游模型名 -> 上游模型名 */
    private Map<String, String> modelMapping;
    private Map<String, String> extraHeaders;
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
