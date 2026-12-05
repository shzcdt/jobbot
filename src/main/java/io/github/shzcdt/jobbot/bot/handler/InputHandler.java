package io.github.shzcdt.jobbot.bot.handler;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.state.DialogState;

/**
 * Хендлер текстового апдейта для конкретного состояния диалога
 * (паттерн «enum + хендлер-на-состояние», architecture-map раздел 3).
 * Хендлер сам переводит состояние диалога и возвращает ответ.
 */
public interface InputHandler {

    DialogState state();

    OutgoingMessage handle(BotUpdate update);
}
