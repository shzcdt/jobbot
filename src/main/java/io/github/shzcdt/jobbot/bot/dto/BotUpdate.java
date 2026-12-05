package io.github.shzcdt.jobbot.bot.dto;

/**
 * Собственный DTO входящего апдейта (правило ADR-0001 п.4: типы org.telegram.*
 * не покидают пакет bot/). Для callback-апдейтов chatId = id отправителя
 * (v1 — только личные чаты, где chat id == user id).
 */
public record BotUpdate(
        Long updateId,
        Long chatId,
        Long telegramUserId,
        String username,
        String text,          // для текстовых сообщений, иначе null
        String callbackData   // для callback-кнопок, иначе null
) {

    public boolean isCallback() {
        return callbackData != null;
    }
}
