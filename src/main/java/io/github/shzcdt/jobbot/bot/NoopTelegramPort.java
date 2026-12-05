package io.github.shzcdt.jobbot.bot;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Запасной транспорт, когда BOT_TOKEN не задан (тесты/CI): отправка никуда не идёт.
 * Позволяет поднимать контекст и гонять юнит-тесты без реального бота.
 */
public class NoopTelegramPort implements TelegramPort {

    private static final Logger log = LoggerFactory.getLogger(NoopTelegramPort.class);

    @Override
    public void send(OutgoingMessage message) {
        log.debug("[noop] would send to {}: {}", message.chatId(), message.text());
    }
}
