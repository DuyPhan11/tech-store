package com.techstore.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Nguồn thời gian dùng chung (UC17, ADR-030): giờ hệ thống; test thay bằng Clock cố định (@Primary). */
@Configuration
public class ClockConfig {

    @Bean
    public Clock systemClock() {
        return Clock.systemDefaultZone();
    }
}
