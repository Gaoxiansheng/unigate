package io.unigate.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Data;

/** 全局配置，绑定 unigate.* 前缀。 */
@Data
@ConfigurationProperties(prefix = "unigate")
public class AppProperties {

    /** 管理面 Bearer Token，生产必须 ≥32 字符。 */
    private String adminToken = "dev-admin-token-change-me-1234567890abcdef";

    /** 单渠道失败后最大尝试次数（含首次）。 */
    private int maxAttempts = 3;

    /** 流式是否开启失败切换。 */
    private boolean streamFailover = true;

    private Upstream upstream = new Upstream();
    private Audit audit = new Audit();

    @Data
    public static class Upstream {
        private int connectTimeoutMs = 10000;
        private int responseTimeoutSeconds = 60;
        private int readTimeoutSeconds = 300;
    }

    @Data
    public static class Audit {
        private boolean enabled = true;
        /** 默认策略：audit / warn / redact / block */
        private String defaultStrategy = "audit";
        private List<String> builtinRules = new ArrayList<>();
    }
}
