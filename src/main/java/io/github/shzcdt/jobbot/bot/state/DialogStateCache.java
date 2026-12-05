package io.github.shzcdt.jobbot.bot.state;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Состояние диалога в памяти (architecture-map, раздел 3: in-memory v1).
 * Ограничение (осознанное): теряется при рестарте и не шарится между инстансами —
 * переезд в Redis/БД описан в docs/future-work.md.
 */
@Component
public class DialogStateCache {

    private final Map<Long, DialogState> states = new ConcurrentHashMap<>();
    private final Map<Long, OrderDraft> orderDrafts = new ConcurrentHashMap<>();

    public DialogState stateOf(Long telegramUserId) {
        return states.getOrDefault(telegramUserId, DialogState.MAIN_MENU);
    }

    public void setState(Long telegramUserId, DialogState state) {
        states.put(telegramUserId, state);
    }

    public OrderDraft draftOf(Long telegramUserId) {
        return orderDrafts.get(telegramUserId);
    }

    public void setDraft(Long telegramUserId, OrderDraft draft) {
        orderDrafts.put(telegramUserId, draft);
    }

    public void clearDialog(Long telegramUserId) {
        states.remove(telegramUserId);
        orderDrafts.remove(telegramUserId);
    }
}
