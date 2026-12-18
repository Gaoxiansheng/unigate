package io.unigate;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import io.unigate.config.AppProperties;

/** UniGate 启动入口。 */
@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
@EnableScheduling
public class UniGateApplication {
    public static void main(String[] args) {
        SpringApplication.run(UniGateApplication.class, args);
    }
}
