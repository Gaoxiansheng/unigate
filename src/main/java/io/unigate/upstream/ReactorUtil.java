package io.unigate.upstream;

import java.util.function.Function;

import reactor.core.publisher.Flux;
import reactor.core.publisher.SynchronousSink;

/** Reactor 工具类：map 不允许返回 null，这里提供可安全跳过 null 的 handle。 */
public final class ReactorUtil {
    private ReactorUtil() {}

    /** 等价于 stream.map(fn) 但 fn 返回 null 时跳过该元素。 */
    public static <T, R> Flux<R> mapNotNull(Flux<T> source, Function<T, R> fn) {
        return source.handle((T item, SynchronousSink<R> sink) -> {
            R r = fn.apply(item);
            if (r != null) sink.next(r);
        });
    }
}
