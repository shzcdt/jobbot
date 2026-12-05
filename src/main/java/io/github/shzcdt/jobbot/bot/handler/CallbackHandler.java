package io.github.shzcdt.jobbot.bot.handler;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;

/**
 * Хендлер callback-кнопок по префиксу callback_data (схема prefix:payload,
 * architecture-map раздел 3; лимит Bot API — 64 байта).
 */
public interface CallbackHandler {

    /** Префикс callback_data, например "role", "order", "menu". */
    String prefix();

    OutgoingMessage handle(BotUpdate update);
}
