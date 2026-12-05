package io.github.shzcdt.jobbot.bot.handler;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.state.DialogState;
import io.github.shzcdt.jobbot.bot.state.DialogStateCache;
import io.github.shzcdt.jobbot.bot.state.OrderDraft;
import org.springframework.stereotype.Component;

/**
 * Шаг FSM «Название задания» (5–255 символов).
 */
@Component
public class AskTitleHandler implements InputHandler {

    public static final int MIN_LENGTH = 5;
    public static final int MAX_LENGTH = 255;

    private final DialogStateCache cache;

    public AskTitleHandler(DialogStateCache cache) {
        this.cache = cache;
    }

    @Override
    public DialogState state() {
        return DialogState.ORDER_ASK_TITLE;
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String title = update.text() == null ? "" : update.text().trim();
        if (title.length() < MIN_LENGTH || title.length() > MAX_LENGTH) {
            return OutgoingMessage.of(update.chatId(),
                    "Название должно быть от %d до %d символов. Попробуй ещё раз:".formatted(MIN_LENGTH, MAX_LENGTH));
        }
        OrderDraft draft = cache.draftOf(update.telegramUserId());
        cache.setDraft(update.telegramUserId(),
                draft == null ? new OrderDraft(title, null, null) : draft.withTitle(title));
        cache.setState(update.telegramUserId(), DialogState.ORDER_ASK_DESCRIPTION);
        return OutgoingMessage.of(update.chatId(), "Название записал ✅\nТеперь опиши задание (10–4000 символов):");
    }
}
