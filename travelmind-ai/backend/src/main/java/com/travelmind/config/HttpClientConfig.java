package com.travelmind.config;

import java.time.Duration;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class HttpClientConfig {

    /** One shared client for outside services, with timeouts so a slow API never hangs a request. */
    @Bean
    @org.springframework.context.annotation.Primary
    RestClient externalRestClient(RestClient.Builder builder, AppProperties props) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(Duration.ofSeconds(8))
                .withReadTimeout(Duration.ofSeconds(45));
        return builder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(settings))
                .defaultHeader("User-Agent", props.userAgent())
                .build();
    }

    /**
     * Client for Overpass and routing, with shorter timeouts. A busy server either answers 429/504 at once
     * or stalls, so we give up quickly and move on to the next mirror instead of making the user wait.
     */
    @Bean
    RestClient quickRestClient(RestClient.Builder builder, AppProperties props) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(Duration.ofSeconds(5))
                .withReadTimeout(Duration.ofSeconds(22));
        return builder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(settings))
                .defaultHeader("User-Agent", props.userAgent())
                .build();
    }

    /** Overpass queries carry a 25 second server-side limit, so we wait a little longer than that. */
    @Bean
    RestClient overpassRestClient(RestClient.Builder builder, AppProperties props) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(Duration.ofSeconds(5))
                .withReadTimeout(Duration.ofSeconds(30));
        return builder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(settings))
                .defaultHeader("User-Agent", props.userAgent())
                .build();
    }

    /**
     * Client for the AI. A model that hasn't answered in 25 seconds is usually stuck under load, so we stop
     * waiting and the next model in the list gets the request.
     */
    @Bean
    RestClient aiRestClient(RestClient.Builder builder, AppProperties props) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(Duration.ofSeconds(8))
                .withReadTimeout(Duration.ofSeconds(25));
        return builder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(settings))
                .defaultHeader("User-Agent", props.userAgent())
                .build();
    }
}
