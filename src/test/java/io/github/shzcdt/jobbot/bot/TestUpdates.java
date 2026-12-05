package io.github.shzcdt.jobbot.bot;

import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.chat.Chat;
import org.telegram.telegrambots.meta.api.objects.message.Message;

/**
 * Фабрика фейковых Update для тестов бот-слоя.
 * В личном чате chat id == user id. Chat/User — через @SuperBuilder
 * (публичные конструкторы подавлены билдером).
 */
public final class TestUpdates {

    private TestUpdates() {
    }

    public static Update textUpdate(int updateId, long chatId, String text) {
        Update update = new Update();
        update.setUpdateId(updateId);
        Message message = new Message();
        message.setChat(Chat.builder().id(chatId).type("private").build());
        message.setFrom(user(chatId));
        message.setText(text);
        update.setMessage(message);
        return update;
    }

    public static Update callbackUpdate(int updateId, long chatId, String data) {
        Update update = new Update();
        update.setUpdateId(updateId);
        CallbackQuery callbackQuery = new CallbackQuery();
        callbackQuery.setFrom(user(chatId));
        callbackQuery.setData(data);
        update.setCallbackQuery(callbackQuery);
        return update;
    }

    private static User user(long id) {
        return User.builder().id(id).firstName("Ivan").isBot(false).userName("ivan").build();
    }
}
