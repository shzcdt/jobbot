package io.github.shzcdt.jobbot.bot;

import io.github.shzcdt.jobbot.config.BotProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;

/**
 * Сборка Telegram-транспорта: без токена — Noop-порт (тесты/CI),
 * с токеном — OkHttp-клиент + long polling-бот официального стартера.
 */
@Configuration
public class TelegramBotConfig {

    @Bean
    public TelegramPort telegramPort(BotProperties properties) {
        if (properties.token() == null || properties.token().isBlank()) {
            return new NoopTelegramPort();
        }
        return new OkHttpTelegramAdapter(new OkHttpTelegramClient(properties.token()));
    }

    @Bean
    @ConditionalOnExpression("!'${bot.token:}'.isBlank()")
    public JobBotLongPollingBot jobBotLongPollingBot(BotProperties properties, TelegramFacade facade) {
        return new JobBotLongPollingBot(properties.token(), facade);
    }
}
