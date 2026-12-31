package io.github.shzcdt.jobbot.bot.handler.callback;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.handler.CallbackHandler;
import io.github.shzcdt.jobbot.domain.UserRole;
import io.github.shzcdt.jobbot.service.UserService;
import org.springframework.stereotype.Component;

/**
 * Смена роли: callback_data = "role:switch:{EXECUTOR|CUSTOMER}".
 */
@Component
public class RoleCallbackHandler implements CallbackHandler {

    private final UserService userService;

    public RoleCallbackHandler(UserService userService) {
        this.userService = userService;
    }

    @Override
    public String prefix() {
        return "role";
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String[] parts = update.callbackData().split(":");
        if (parts.length != 3) {
            return OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
        }
        UserRole role;
        try {
            role = UserRole.valueOf(parts[2]);
        } catch (IllegalArgumentException e) {
            return OutgoingMessage.of(update.chatId(), "🤔 Неизвестная роль");
        }
        if (role == UserRole.ADMIN || !"switch".equals(parts[1])) {
            return OutgoingMessage.of(update.chatId(), "🤔 Неизвестная роль");
        }
        userService.setRole(update.telegramUserId(), update.username(), role);
        String hint = role == UserRole.EXECUTOR
                ? "теперь ты можешь откликаться на задания"
                : "теперь ты можешь размещать задания";
        return OutgoingMessage.of(update.chatId(), "✅ Роль обновлена: %s — %s".formatted(role, hint));
    }
}
