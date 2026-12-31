package io.github.shzcdt.jobbot.bot;

import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.handler.CallbackHandler;
import io.github.shzcdt.jobbot.bot.handler.InputHandler;
import io.github.shzcdt.jobbot.bot.state.DialogState;
import io.github.shzcdt.jobbot.bot.state.DialogStateCache;
import io.github.shzcdt.jobbot.bot.state.DialogStateException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.meta.api.objects.Update;

/**
 * Единственная точка входа обновлений Telegram (паттерн фасада, architecture-map раздел 2):
 * Update → BotUpdate (маппер) → роутинг по callback-префиксам и состояниям диалога.
 * Типы org.telegram.* не покидают пакет bot/.
 */
@Component
public class TelegramFacade implements LongPollingUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(TelegramFacade.class);

    private final TelegramUpdateMapper mapper;
    private final Map<DialogState, InputHandler> stateHandlers;
    private final Map<String, CallbackHandler> callbackHandlers;
    private final DialogStateCache cache;
    private final TelegramPort port;
    private final ChatRateLimiter rateLimiter;

    public TelegramFacade(TelegramUpdateMapper mapper,
                          List<InputHandler> inputHandlers,
                          List<CallbackHandler> callbackHandlers,
                          DialogStateCache cache,
                          TelegramPort port,
                          ChatRateLimiter rateLimiter) {
        this.mapper = mapper;
        this.cache = cache;
        this.port = port;
        this.rateLimiter = rateLimiter;
        this.stateHandlers = inputHandlers.stream()
                .collect(Collectors.toUnmodifiableMap(InputHandler::state, Function.identity()));
        Map<String, CallbackHandler> byPrefix = new HashMap<>();
        for (CallbackHandler handler : callbackHandlers) {
            CallbackHandler previous = byPrefix.putIfAbsent(handler.prefix(), handler);
            if (previous != null) {
                throw new IllegalStateException("Duplicate callback prefix: " + handler.prefix());
            }
        }
        this.callbackHandlers = Map.copyOf(byPrefix);
    }

    @Override
    public void consume(List<Update> updates) {
        for (Update update : updates) {
            mapper.map(update).ifPresent(botUpdate -> {
                // throttling: молча отбрасываем флуд (architecture-map раздел 9)
                if (rateLimiter.allows(botUpdate)) {
                    route(botUpdate);
                }
            });
        }
    }

    void route(BotUpdate update) {
        try {
            if (update.isCallback()) {
                routeCallback(update);
            } else {
                routeText(update);
            }
        } catch (DialogStateException e) {
            sendFallback(update, e.getMessage());
        } catch (Exception e) {
            log.error("Failed to handle update #{}", update.updateId(), e);
            sendFallback(update, "⚠️ Что-то сломалось. Попробуй ещё раз или напиши /start");
        }
    }

    private void sendFallback(BotUpdate update, String text) {
        try {
            port.send(OutgoingMessage.of(update.chatId(), text));
        } catch (RuntimeException transportFailure) {
            log.warn("Failed to send fallback for update #{}", update.updateId());
        }
    }

    private void routeCallback(BotUpdate update) {
        String prefix = update.callbackData().split(":", 2)[0];
        CallbackHandler handler = callbackHandlers.get(prefix);
        if (handler == null) {
            port.send(OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие. Напиши /start"));
            return;
        }
        port.send(handler.handle(update));
    }

    private void routeText(BotUpdate update) {
        String text = update.text() == null ? "" : update.text().trim();
        if (text.equalsIgnoreCase("/start")) {
            cache.clearDialog(update.telegramUserId());
        }
        InputHandler handler = stateHandlers.get(cache.stateOf(update.telegramUserId()));
        if (handler == null) {
            port.send(OutgoingMessage.of(update.chatId(), "🤔 Напиши /start, чтобы начать"));
            return;
        }
        port.send(handler.handle(update));
    }
}
