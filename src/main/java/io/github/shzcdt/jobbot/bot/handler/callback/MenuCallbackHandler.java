package io.github.shzcdt.jobbot.bot.handler.callback;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.handler.CallbackHandler;
import org.springframework.stereotype.Component;

/**
 * Прочие пункты меню. menu:myorders — заглушка до фазы 3 (список заказов).
 */
@Component
public class MenuCallbackHandler implements CallbackHandler {

    @Override
    public String prefix() {
        return "menu";
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String[] parts = update.callbackData().split(":");
        if (parts.length == 2 && "myorders".equals(parts[1])) {
            return OutgoingMessage.of(update.chatId(),
                    "📚 Список заказов появится в фазе 3 (пока создаются только черновики).");
        }
        return OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
    }
}
