package com.topicmatching.application;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class SubmissionLimitConfig {

    @Bean
    WebMvcConfigurer submissionLimit(Clock clock) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new SubmissionLimitInterceptor(clock))
                        .addPathPatterns("/api/student/applications/**", "/api/student/rounds/*/application-order");
            }
        };
    }
}
