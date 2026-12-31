package io.github.shzcdt.jobbot.bot.state;

import java.util.UUID;

public interface DialogStateCache {

    DialogSnapshot snapshot(Long userId);

    void put(Long userId, DialogSnapshot snapshot);

    boolean compareAndSet(Long userId, DialogSnapshot expected, DialogSnapshot replacement);

    void clearDialog(Long userId);

    default DialogState stateOf(Long userId) {
        DialogSnapshot current = snapshot(userId);
        return current == null ? DialogState.MAIN_MENU : current.state();
    }

    default void begin(Long userId) {
        put(userId, new DialogSnapshot(UUID.randomUUID(), UUID.randomUUID(),
                DialogState.ORDER_ASK_TITLE, new OrderDraft(null, null, null)));
    }

    default DialogSnapshot require(Long userId, DialogState expectedState) {
        DialogSnapshot current = snapshot(userId);
        if (current == null || current.state() != expectedState) {
            throw DialogStateException.changed();
        }
        return current;
    }

    default void advance(Long userId, DialogSnapshot current, DialogState state, OrderDraft draft) {
        var next = new DialogSnapshot(current.flowId(), UUID.randomUUID(), state, draft);
        if (!compareAndSet(userId, current, next)) {
            throw DialogStateException.changed();
        }
    }
}
