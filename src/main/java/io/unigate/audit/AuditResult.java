package io.unigate.audit;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/** 审计结果：风险等级与命中详情。 */
@Data
public class AuditResult {
    /** clean / info / low / medium / high / critical */
    private String level = "clean";
    private int score = 0;
    private List<Hit> hits = new ArrayList<>();
    /** 最终决策：pass / warn / redact / block */
    private String decision = "pass";
    /** 脱敏后的文本（decision=redact 时有效） */
    private String redacted;

    @Data
    public static class Hit {
        private String ruleId;
        private String name;
        private String category;
        private String severity;
        private String strategy;
        private String matched;
        private String position;
    }

    public boolean isBlocked() {
        return "block".equals(decision);
    }

    public void addHit(Hit h) {
        this.hits.add(h);
    }
}
