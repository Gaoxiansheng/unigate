package io.unigate.model.entity;

import java.time.LocalDateTime;

import lombok.Data;

/** 数据面访问密钥（sk-ug-*）。 */
@Data
public class ApiKey {
    private String id;
    private String name;
    private String token;
    private long quota;       // -1 表示不限
    private long used;
    private boolean enabled;
    private LocalDateTime createdAt;
}
