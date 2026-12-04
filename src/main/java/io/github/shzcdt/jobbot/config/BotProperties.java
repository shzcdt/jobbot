package io.github.shzcdt.jobbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Настройки Telegram-бота (секция "bot" в application.yml).
 * Токен приходит только из окружения/.env — в репозитории его нет.
 */
@ConfigurationProperties(prefix = "bot")
public record BotProperties(String token, String username) {
}
