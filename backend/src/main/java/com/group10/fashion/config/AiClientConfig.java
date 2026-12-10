package com.group10.fashion.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class AiClientConfig {

    // without timeouts a hung ai-service would hold a backend thread forever
    // @Primary: chỗ nào chỉ xin "một RestClient" (vd HealthController) vẫn nhận bean này như trước
    @Primary
    @Bean
    RestClient aiRestClient(RestClient.Builder builder,
                            @Value("${app.ai-service.url}") String baseUrl,
                            @Value("${app.ai-service.timeout}") Duration timeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        return builder.baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    // Client riêng cho gợi ý outfit: kết nối vẫn phải nhanh, nhưng được chờ kết quả lâu hơn.
    @Bean
    RestClient aiSuggestRestClient(RestClient.Builder builder,
                                   @Value("${app.ai-service.url}") String baseUrl,
                                   @Value("${app.ai-service.suggest-timeout}") Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(readTimeout);
        return builder.baseUrl(baseUrl).requestFactory(requestFactory).build();
    }
}
