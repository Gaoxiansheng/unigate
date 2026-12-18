package io.unigate.upstream;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/** 上游适配器注册表。 */
@Component
public class AdapterRegistry {
    private final Map<String, UpstreamAdapter> adapters;

    public AdapterRegistry(List<UpstreamAdapter> list) {
        this.adapters = list.stream().collect(Collectors.toMap(UpstreamAdapter::protocol, Function.identity(), (a, b) -> a));
    }

    public UpstreamAdapter get(String protocol) {
        UpstreamAdapter a = adapters.get(protocol == null ? "openai" : protocol);
        if (a == null) throw new IllegalArgumentException("不支持的上游协议: " + protocol);
        return a;
    }
}
