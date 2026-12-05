package io.github.shzcdt.jobbot.bot;

/** Кнопка инлайн-клавиатуры: label показывается юзеру, callbackData уходит в BotUpdate. */
public record InlineButton(String label, String callbackData) {
}
