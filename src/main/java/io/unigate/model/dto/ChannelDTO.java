package io.unigate.model.dto;

import java.util.List;
import java.util.Map;

import lombok.Data;

/** 渠道创建/更新入参。 */
@Data
public class ChannelDTO {
    private String name;
    private String protocol = "openai";
    private String baseUrl;
    private List<String> models;
    private int priority = 0;
    private int weight = 1;
    private boolean enabled = true;
    private Map<String, String> modelMapping;
    private Map<String, String> extraHeaders;
    private String description;
    /** 初始/追加的 API Key 列表 */
    private List<KeyInput> keys;

    @Data
    public static class KeyInput {
        private String apiKey;
        private int weight = 1;
    }
}
