package io.github.shzcdt.jobbot.bot.handler;

import io.github.shzcdt.jobbot.bot.InlineButton;
import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.state.DialogState;
import io.github.shzcdt.jobbot.bot.state.DialogStateCache;
import io.github.shzcdt.jobbot.bot.state.OrderDraft;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Шаг FSM «Цена»: парсинг BigDecimal (запятая или точка), > 0, ≤ 2 знака после запятой
 * (в БД NUMERIC(19,4), но для RUB копейки — максимум).
 */
@Component
public class AskPriceHandler implements InputHandler {

    private final DialogStateCache cache;

    public AskPriceHandler(DialogStateCache cache) {
        this.cache = cache;
    }

    @Override
    public DialogState state() {
        return DialogState.ORDER_ASK_PRICE;
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String raw = update.text() == null ? "" : update.text().trim().replace(',', '.');
        BigDecimal price;
        try {
            price = new BigDecimal(raw).stripTrailingZeros();
        } catch (NumberFormatException e) {
            return OutgoingMessage.of(update.chatId(), "Не понял цену 🤔 Пример: 500 или 500.50");
        }
        if (price.signum() <= 0) {
            return OutgoingMessage.of(update.chatId(), "Цена должна быть больше нуля. Попробуй ещё раз:");
        }
        if (price.scale() > 2) {
            return OutgoingMessage.of(update.chatId(), "Не больше двух знаков после запятой (копейки). Попробуй ещё раз:");
        }

        OrderDraft draft = cache.draftOf(update.telegramUserId());
        cache.setDraft(update.telegramUserId(), draft.withPrice(price));
        cache.setState(update.telegramUserId(), DialogState.ORDER_CONFIRM);

        OrderDraft complete = cache.draftOf(update.telegramUserId());
        String summary = "Проверь задание:\n\n📋 %s\n\n%s\n\n💰 %s ₽".formatted(
                complete.title(), complete.description(), price.toPlainString());
        return OutgoingMessage.withButtons(update.chatId(), summary, List.of(
                List.of(new InlineButton("✅ Разместить", "order:confirm")),
                List.of(new InlineButton("❌ Отмена", "order:cancel"))));
    }
}
