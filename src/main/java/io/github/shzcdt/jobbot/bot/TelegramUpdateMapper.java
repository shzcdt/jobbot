package io.github.shzcdt.jobbot.bot;

import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.message.Message;

/**
 * Граница с библиотекой: Update (org.telegram) → BotUpdate (наш DTO).
 * Единственное место в проекте, читающее поля org.telegram.*.
 */
@Component
public class TelegramUpdateMapper {

    public Optional<BotUpdate> map(Update update) {
        if (update == null) {
            return Optional.empty();
        }
        Message message = update.getMessage();
        if (message != null && message.getText() != null) {
            User from = message.getFrom();
            return Optional.of(new BotUpdate(
                    update.getUpdateId() == null ? null : update.getUpdateId().longValue(),
                    message.getChatId(),
                    from.getId(),
                    from.getUserName(),
                    message.getText(),
                    null));
        }
        CallbackQuery callback = update.getCallbackQuery();
        if (callback != null) {
            User from = callback.getFrom();
            // v1: только личные чаты → chatId == id отправителя
            return Optional.of(new BotUpdate(
                    update.getUpdateId() == null ? null : update.getUpdateId().longValue(),
                    from.getId(),
                    from.getId(),
                    from.getUserName(),
                    null,
                    callback.getData()));
        }
        return Optional.empty();
    }
}
