package io.github.shzcdt.jobbot.bot;

/**
 * Исходящий транспорт бота (architecture-map, раздел 2: «бот — это ещё один транспорт»).
 * Хендлеры и тесты зависят только от этого интерфейса; реальная реализация —
 * OkHttpTelegramAdapter (TelegramClient библиотеки), в тестах — мок.
 */
public interface TelegramPort {

    void send(OutgoingMessage message);
}
