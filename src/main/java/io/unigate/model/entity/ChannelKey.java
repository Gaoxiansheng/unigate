package io.unigate.model.entity;

import java.time.LocalDateTime;

import lombok.Data;

/** 渠道下的单个 API Key，支持多 Key 加权负载。 */
@Data
public class ChannelKey {
    private String id;
    private String channelId;
    private String apiKey;
    private int weight;
    private boolean enabled;
    private LocalDateTime createdAt;
}
