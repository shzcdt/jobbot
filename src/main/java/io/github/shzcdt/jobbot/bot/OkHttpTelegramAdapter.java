package io.github.shzcdt.jobbot.bot;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

/**
 * Реальный транспорт: TelegramClient библиотеки telegrambots (ADR-0001 п.3).
 * Единственное место, конвертирующее OutgoingMessage → SendMessage.
 */
public class OkHttpTelegramAdapter implements TelegramPort {

    private static final Logger log = LoggerFactory.getLogger(OkHttpTelegramAdapter.class);

    private final OkHttpTelegramClient client;

    public OkHttpTelegramAdapter(OkHttpTelegramClient client) {
        this.client = client;
    }

    @Override
    public void send(OutgoingMessage message) {
        SendMessage sendMessage = new SendMessage(String.valueOf(message.chatId()), message.text());
        if (message.buttons() != null && !message.buttons().isEmpty()) {
            List<InlineKeyboardRow> rows = message.buttons().stream()
                    .map(row -> new InlineKeyboardRow(
                            row.stream()
                                    .map(b -> {
                                        InlineKeyboardButton button = new InlineKeyboardButton(b.label());
                                        button.setCallbackData(b.callbackData());
                                        return button;
                                    })
                                    .toList()))
                    .toList();
            sendMessage.setReplyMarkup(new InlineKeyboardMarkup(rows));
        }
        try {
            client.execute(sendMessage);
        } catch (TelegramApiException e) {
            // Транспорт не роняет обработку апдейта: фасад и хендлеры должны продолжить работу
            log.error("Failed to send message to chat {}", message.chatId(), e);
        }
    }
}
