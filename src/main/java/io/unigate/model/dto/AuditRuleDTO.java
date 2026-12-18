package io.unigate.model.dto;

import lombok.Data;

/** 审计规则创建/更新入参。 */
@Data
public class AuditRuleDTO {
    private String name;
    private String category;
    private String pattern;
    private String severity = "medium";
    private String strategy = "audit";
    private boolean enabled = true;
    private String description;
}
