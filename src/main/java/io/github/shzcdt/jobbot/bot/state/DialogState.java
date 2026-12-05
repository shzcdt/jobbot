package io.github.shzcdt.jobbot.bot.state;

/**
 * Состояния диалога пользователя (FSM на enum — architecture-map, раздел 3).
 * ORDER_* — диалог создания заказа (аналог states/ из Python-прототипа).
 */
public enum DialogState {
    /** Главное меню: команды и callback-кнопки. */
    MAIN_MENU,
    ORDER_ASK_TITLE,
    ORDER_ASK_DESCRIPTION,
    ORDER_ASK_PRICE,
    ORDER_CONFIRM
}
