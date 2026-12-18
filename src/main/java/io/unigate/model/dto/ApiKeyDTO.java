package io.unigate.model.dto;

import lombok.Data;

/** 数据面密钥创建/更新入参。 */
@Data
public class ApiKeyDTO {
    private String name;
    private long quota = -1;
    private boolean enabled = true;
}
