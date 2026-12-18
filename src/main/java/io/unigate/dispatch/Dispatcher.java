package io.unigate.dispatch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.stereotype.Component;

import io.unigate.common.ApiException;
import io.unigate.model.entity.Channel;
import io.unigate.model.entity.ChannelKey;
import io.unigate.repository.ChannelRepository;
import lombok.RequiredArgsConstructor;

/**
 * 智能调度：优先级 + 权重负载均衡、多 Key 加权轮询、模型映射、故障切换候选。
 * 代理层先取候选渠道列表逐个尝试，失败则按排除集合切换下一个候选。
 */
@Component
@RequiredArgsConstructor
public class Dispatcher {
    private final ChannelRepository channelRepo;

    /**
     * 返回可用候选渠道（按优先级降序、同优先级内按权重降序），排除已失败渠道。
     */
    public List<Channel> candidates(String model, Set<String> excludeChannelIds) {
        List<Channel> list = new ArrayList<>();
        for (Channel c : channelRepo.findAllEnabled()) {
            if (excludeChannelIds != null && excludeChannelIds.contains(c.getId())) continue;
            if (!supports(c, model)) continue;
            list.add(c);
        }
        list.sort(Comparator.comparingInt(Channel::getPriority).reversed()
                .thenComparing(Comparator.comparingInt(Channel::getWeight).reversed()));
        return list;
    }

    /** 为给定渠道按权重选一个 Key，并解析上游模型名。 */
    public RoutePlan plan(Channel channel, String model) {
        List<ChannelKey> keys = channelRepo.findKeys(channel.getId());
        if (keys.isEmpty()) {
            throw ApiException.badGateway("渠道「" + channel.getName() + "」未配置可用的 API Key");
        }
        ChannelKey key = weightedPick(keys);
        String upstreamModel = resolveModel(channel, model);
        return new RoutePlan(channel, key, upstreamModel);
    }

    /** 兼容旧调用：直接给出一个随机候选计划。 */
    public RoutePlan select(String model, Set<String> excludeChannelIds) {
        List<Channel> cs = candidates(model, excludeChannelIds);
        if (cs.isEmpty()) throw ApiException.badGateway("没有可用渠道支持模型: " + model);
        Channel channel = weightedPickTopPriority(cs);
        return plan(channel, model);
    }

    private boolean supports(Channel c, String model) {
        if (c.getModels() == null || c.getModels().isEmpty()) return true;
        if (c.getModels().contains(model)) return true;
        return c.getModelMapping() != null && c.getModelMapping().containsKey(model);
    }

    /**
     * 模型映射：下游模型名 -> 上游模型名。未映射则原样透传。
     */
    public String resolveModel(Channel channel, String downstreamModel) {
        if (channel.getModelMapping() != null && channel.getModelMapping().containsKey(downstreamModel)) {
            return channel.getModelMapping().get(downstreamModel);
        }
        return downstreamModel;
    }

    /** 只在高优先级层内按权重随机（用于 select 兼容方法）。 */
    private Channel weightedPickTopPriority(List<Channel> cs) {
        int max = cs.stream().mapToInt(Channel::getPriority).max().orElse(0);
        List<Channel> top = cs.stream().filter(c -> c.getPriority() == max).toList();
        int total = top.stream().mapToInt(c -> Math.max(1, c.getWeight())).sum();
        int r = ThreadLocalRandom.current().nextInt(total);
        int acc = 0;
        for (Channel c : top) {
            acc += Math.max(1, c.getWeight());
            if (r < acc) return c;
        }
        return top.get(top.size() - 1);
    }

    private ChannelKey weightedPick(List<ChannelKey> keys) {
        int total = keys.stream().mapToInt(k -> Math.max(1, k.getWeight())).sum();
        int r = ThreadLocalRandom.current().nextInt(total);
        int acc = 0;
        for (ChannelKey k : keys) {
            acc += Math.max(1, k.getWeight());
            if (r < acc) return k;
        }
        return keys.get(keys.size() - 1);
    }
}
