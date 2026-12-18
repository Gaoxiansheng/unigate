package io.unigate.protocol;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/** 协议编解码器注册表。 */
@Component
public class ProtocolRegistry {
    private final Map<String, ProtocolCodec> codecs;

    public ProtocolRegistry(List<ProtocolCodec> list) {
        this.codecs = list.stream().collect(Collectors.toMap(ProtocolCodec::name, Function.identity()));
    }

    public ProtocolCodec get(String name) {
        ProtocolCodec c = codecs.get(name);
        if (c == null) throw new IllegalArgumentException("不支持的下游协议: " + name);
        return c;
    }
}
