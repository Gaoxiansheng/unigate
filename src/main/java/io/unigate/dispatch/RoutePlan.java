package io.unigate.dispatch;

import io.unigate.model.entity.Channel;
import io.unigate.model.entity.ChannelKey;
import lombok.AllArgsConstructor;
import lombok.Data;

/** 一次调度结果：渠道 + 选中的 Key + 实际上游模型名。 */
@Data
@AllArgsConstructor
public class RoutePlan {
    private Channel channel;
    private ChannelKey key;
    private String upstreamModel;
}
