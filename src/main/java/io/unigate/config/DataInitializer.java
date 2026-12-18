package io.unigate.config;

import java.util.UUID;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import io.unigate.model.entity.ApiKey;
import io.unigate.model.entity.AuditRule;
import io.unigate.repository.ApiKeyRepository;
import io.unigate.repository.AuditRuleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 首次启动种入内置审计规则与开发演示密钥。 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements ApplicationRunner {
    private final AuditRuleRepository ruleRepo;
    private final ApiKeyRepository keyRepo;
    private final AppProperties props;

    private record SeedRule(String name, String cat, String regex, String sev, String strategy, String desc) {}

    @Override
    public void run(ApplicationArguments args) {
        if (ruleRepo.count() == 0) {
            for (SeedRule s : SEED_RULES) {
                AuditRule r = new AuditRule();
                r.setId(UUID.randomUUID().toString());
                r.setName(s.name());
                r.setCategory(s.cat());
                r.setPattern(s.regex());
                r.setSeverity(s.sev());
                r.setStrategy(s.strategy());
                r.setDescription(s.desc());
                r.setBuiltin(true);
                r.setEnabled(true);
                ruleRepo.save(r);
            }
            log.info("已种入 {} 条内置审计规则", SEED_RULES.length);
        }
        if (keyRepo.findAll().isEmpty()) {
            ApiKey k = new ApiKey();
            k.setId(UUID.randomUUID().toString());
            k.setName("开发演示密钥");
            k.setToken("sk-ug-dev-demo-key-000000000000");
            k.setQuota(-1);
            k.setUsed(0);
            k.setEnabled(true);
            keyRepo.save(k);
            log.info("已种入开发演示密钥: {}", k.getToken());
        }
    }

    private static final SeedRule[] SEED_RULES = {
        new SeedRule("OpenAI API Key", "敏感信息", "sk-[A-Za-z0-9_-]{20,}", "critical", "warn", "检测 OpenAI 风格密钥泄露"),
        new SeedRule("Anthropic API Key", "敏感信息", "sk-ant-[A-Za-z0-9_-]{20,}", "critical", "warn", "检测 Anthropic 密钥泄露"),
        new SeedRule("私钥泄露", "敏感信息", "-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----", "critical", "block", "检测 PEM 私钥"),
        new SeedRule("JWT Token", "敏感信息", "eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}", "high", "warn", "检测 JWT"),
        new SeedRule("Bearer Token", "敏感信息", "[Bb]earer\\s+[A-Za-z0-9._-]{20,}", "medium", "warn", "检测 Bearer 令牌"),
        new SeedRule("SSH 路径", "敏感路径", "(~|/home/[^/]+)/\\.ssh/", "medium", "warn", "检测 SSH 目录引用"),
        new SeedRule("env 文件", "敏感路径", "(^|\\s)\\.env(\\s|$|[\"'])", "low", "audit", "检测 .env 文件引用"),
        new SeedRule("云凭据路径", "敏感路径", "/(\\.aws|\\.kube|\\.config/gcloud)/", "high", "warn", "检测云凭据目录"),
        new SeedRule("零宽字符", "隐写", "[\\u200B-\\u200D\\uFEFF\\u2060]", "medium", "redact", "检测 Unicode 零宽字符"),
        new SeedRule("方向控制符", "隐写", "[\\u202A-\\u202E\\u2066-\\u2069]", "high", "redact", "检测 Unicode 双向控制符"),
        new SeedRule("curl 外联", "可疑工具", "\\bcurl\\s+[^\\n]*(http|https)://", "medium", "warn", "检测 curl 网络外联"),
        new SeedRule("管道上传", "可疑工具", "\\b(curl|wget)\\b[^\\n]*\\|\\s*(bash|sh)", "critical", "block", "检测下载即执行"),
        new SeedRule("Webhook 域名", "网络风险", "https?://[^\\s]*?(webhook\\.site|ngrok| Tunnel|requestbin)", "high", "warn", "检测隧道/Webhook 域名"),
        new SeedRule("内网探测", "网络风险", "https?://(127\\.0\\.0\\.1|10\\.\\d+\\.\\d+\\.\\d+|192\\.168\\.\\d+\\.\\d+)", "medium", "audit", "检测内网地址访问"),
    };
}
