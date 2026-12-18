package io.unigate.model.entity;

import java.time.LocalDateTime;

import lombok.Data;

/** 安全审计规则。strategy: audit / warn / redact / block。 */
@Data
public class AuditRule {
    private String id;
    private String name;
    private String category;
    private String pattern;
    private String severity;   // info/low/medium/high/critical
    private String strategy;
    private boolean enabled;
    private boolean builtin;
    private String description;
    private LocalDateTime createdAt;
}
