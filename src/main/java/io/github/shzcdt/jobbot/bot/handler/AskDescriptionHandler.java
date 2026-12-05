package io.github.shzcdt.jobbot.bot.handler;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.state.DialogState;
import io.github.shzcdt.jobbot.bot.state.DialogStateCache;
import io.github.shzcdt.jobbot.bot.state.OrderDraft;
import org.springframework.stereotype.Component;

/**
 * Шаг FSM «Описание задания» (10–4000 символов).
 */
@Component
public class AskDescriptionHandler implements InputHandler {

    public static final int MIN_LENGTH = 10;
    public static final int MAX_LENGTH = 4000;

    private final DialogStateCache cache;

    public AskDescriptionHandler(DialogStateCache cache) {
        this.cache = cache;
    }

    @Override
    public DialogState state() {
        return DialogState.ORDER_ASK_DESCRIPTION;
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String description = update.text() == null ? "" : update.text().trim();
        if (description.length() < MIN_LENGTH || description.length() > MAX_LENGTH) {
            return OutgoingMessage.of(update.chatId(),
                    "Описание должно быть от %d до %d символов. Попробуй ещё раз:".formatted(MIN_LENGTH, MAX_LENGTH));
        }
        OrderDraft draft = cache.draftOf(update.telegramUserId());
        cache.setDraft(update.telegramUserId(),
                draft == null ? new OrderDraft(null, description, null) : draft.withDescription(description));
        cache.setState(update.telegramUserId(), DialogState.ORDER_ASK_PRICE);
        return OutgoingMessage.of(update.chatId(), "Описание записал ✅\nТеперь цену в рублях (например, 500.50):");
    }
}
