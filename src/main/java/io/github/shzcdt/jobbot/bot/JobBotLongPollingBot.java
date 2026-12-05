package io.github.shzcdt.jobbot.bot;

import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;

/**
 * Точка входа официального long polling-стартера: отдаёт токен и консьюмера апдейтов.
 * Сам ничего не обрабатывает — всё делает TelegramFacade.
 */
public class JobBotLongPollingBot implements SpringLongPollingBot {

    private final String botToken;
    private final LongPollingUpdateConsumer consumer;

    public JobBotLongPollingBot(String botToken, LongPollingUpdateConsumer consumer) {
        this.botToken = botToken;
        this.consumer = consumer;
    }

    @Override
    public String getBotToken() {
        return botToken;
    }

    @Override
    public LongPollingUpdateConsumer getUpdatesConsumer() {
        return consumer;
    }
}
