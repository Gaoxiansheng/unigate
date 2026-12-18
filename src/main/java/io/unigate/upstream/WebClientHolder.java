package io.unigate.upstream;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import lombok.RequiredArgsConstructor;

/** 持有配置好的 WebClient，供默认方法使用。 */
@Component
@RequiredArgsConstructor
public class WebClientHolder {
    private final WebClient webClient;

    public WebClient client() {
        return webClient;
    }
}
