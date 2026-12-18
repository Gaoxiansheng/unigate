package io.unigate.model.entity;

import java.time.LocalDateTime;

import lombok.Data;

/** 一次调用审计日志。 */
@Data
public class RequestLog {
    private String id;
    private String traceId;
    private String apiKeyId;
    private String channelId;
    private String protocol;
    private String model;
    private Integer status;
    private Long latencyMs;
    private int promptTokens;
    private int completionTokens;
    private String riskLevel;
    private String riskDetail;
    private String requestBody;
    private String responseBody;
    private String error;
    private LocalDateTime createdAt;
}
