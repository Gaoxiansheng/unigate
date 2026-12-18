package io.unigate.audit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import io.unigate.config.AppProperties;
import io.unigate.model.entity.AuditRule;
import io.unigate.repository.AuditRuleRepository;
import lombok.RequiredArgsConstructor;

/** 安全审计引擎：扫描文本命中规则，计算风险等级，执行策略（审计/警告/脱敏/阻断）。 */
@Component
@RequiredArgsConstructor
public class AuditEngine {
    private final AuditRuleRepository ruleRepo;
    private final AppProperties props;

    private static final int[] SEV_SCORE = {0, 10, 30, 50, 75, 100}; // info,low,medium,high,critical 用下标 1..5

    /** 对文本执行审计。 */
    public AuditResult audit(String text) {
        AuditResult result = new AuditResult();
        if (text == null || text.isEmpty() || !props.getAudit().isEnabled()) return result;

        String working = text;
        int maxScore = 0;
        List<AuditRule> blockRules = new ArrayList<>();
        List<AuditRule> redactRules = new ArrayList<>();

        for (AuditRule rule : ruleRepo.findAllEnabled()) {
            Pattern p;
            try { p = Pattern.compile(rule.getPattern()); }
            catch (Exception e) { continue; }
            Matcher m = p.matcher(text);
            if (!m.find()) continue;

            AuditResult.Hit hit = new AuditResult.Hit();
            hit.setRuleId(rule.getId());
            hit.setName(rule.getName());
            hit.setCategory(rule.getCategory());
            hit.setSeverity(rule.getSeverity());
            hit.setStrategy(rule.getStrategy());
            hit.setMatched(mask(m.group()));
            hit.setPosition("offset=" + m.start());
            result.addHit(hit);

            int score = sevScore(rule.getSeverity());
            maxScore = Math.max(maxScore, score);
            if ("block".equals(rule.getStrategy())) blockRules.add(rule);
            else if ("redact".equals(rule.getStrategy())) redactRules.add(rule);

            if ("redact".equals(rule.getStrategy())) {
                try { working = p.matcher(working).replaceAll("[REDACTED]"); } catch (Exception ignore) {}
            }
        }

        result.setScore(maxScore);
        result.setLevel(levelOf(maxScore));
        result.setRedacted(working);

        // 决策优先级：block > redact > warn > 全局策略 > pass
        if (!blockRules.isEmpty()) result.setDecision("block");
        else if (!redactRules.isEmpty()) result.setDecision("redact");
        else if (!result.getHits().isEmpty()) result.setDecision("warn");
        else result.setDecision("pass");
        return result;
    }

    private int sevScore(String sev) {
        return switch (sev == null ? "medium" : sev) {
            case "info" -> 1;
            case "low" -> 30;
            case "medium" -> 50;
            case "high" -> 75;
            case "critical" -> 100;
            default -> 50;
        };
    }

    private String levelOf(int score) {
        if (score == 0) return "clean";
        if (score < 30) return "info";
        if (score < 50) return "low";
        if (score < 75) return "medium";
        if (score < 100) return "high";
        return "critical";
    }

    /** 命中内容脱敏展示，避免日志直接泄露原文。 */
    private String mask(String s) {
        if (s == null) return "";
        if (s.length() <= 6) return s.substring(0, 1) + "***";
        return s.substring(0, 3) + "***" + s.substring(s.length() - 3);
    }
}
