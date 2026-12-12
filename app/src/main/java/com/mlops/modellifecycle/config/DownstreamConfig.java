package com.mlops.modellifecycle.config;

import org.slf4j.MDC;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(DownstreamProperties.class)
public class DownstreamConfig {

    public static final String CORRELATION_HEADER = "X-Correlation-Id";

    @Bean
    public RestClient downstreamRestClient(RestClient.Builder builder, DownstreamProperties props) {
        return downstream(builder, props);
    }

    public static RestClient downstream(RestClient.Builder builder, DownstreamProperties props) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.timeout());
        factory.setReadTimeout(props.timeout());
        return builder
                .baseUrl(props.baseUrl())
                .requestFactory(factory)
                .requestInterceptor((req, body, exec) -> {
                    String id = MDC.get("correlationId");
                    if (id != null) {
                        req.getHeaders().set(CORRELATION_HEADER, id);
                    }
                    return exec.execute(req, body);
                })
                .build();
    }
}
