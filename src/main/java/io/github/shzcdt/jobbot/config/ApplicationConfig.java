package io.github.shzcdt.jobbot.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Общие инфраструктурные бины. Clock — инъекция для тестируемости
 * дедлайнов сделки (24ч на отклик, 14 дней авто-approve).
 */
@Configuration
public class ApplicationConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
