package com.stockanalyzer.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class HttpClientConfig {

    @Bean("yahooPrimaryRestClient")
    public RestClient yahooPrimaryRestClient(AppProperties properties) {
        return buildClient(properties.yahoo().primaryBaseUrl(), properties);
    }

    @Bean("yahooFallbackRestClient")
    public RestClient yahooFallbackRestClient(AppProperties properties) {
        return buildClient(properties.yahoo().fallbackBaseUrl(), properties);
    }

    private RestClient buildClient(String baseUrl, AppProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(properties.yahoo().connectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(properties.yahoo().readTimeoutMs()));

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.USER_AGENT, properties.yahoo().userAgent())
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.ACCEPT_LANGUAGE, "en-US,en;q=0.9")
                .build();
    }
}
