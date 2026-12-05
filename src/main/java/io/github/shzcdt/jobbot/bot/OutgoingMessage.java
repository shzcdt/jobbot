package io.github.shzcdt.jobbot.bot;

import java.util.List;

/**
 * Исходящее сообщение. Отправляется через TelegramPort; bot/-адаптер конвертирует
 * его в SendMessage библиотеки — типы org.telegram.* не утекают наружу (ADR-0001 п.4).
 */
public record OutgoingMessage(Long chatId, String text, List<List<InlineButton>> buttons) {

    public static OutgoingMessage of(Long chatId, String text) {
        return new OutgoingMessage(chatId, text, List.of());
    }

    public static OutgoingMessage withButtons(Long chatId, String text, List<List<InlineButton>> buttons) {
        return new OutgoingMessage(chatId, text, buttons);
    }
}
