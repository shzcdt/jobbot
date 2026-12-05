package io.github.shzcdt.jobbot.bot.handler.callback;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.handler.CallbackHandler;
import io.github.shzcdt.jobbot.bot.state.DialogState;
import io.github.shzcdt.jobbot.bot.state.DialogStateCache;
import io.github.shzcdt.jobbot.bot.state.OrderDraft;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.service.OrderService;
import io.github.shzcdt.jobbot.service.UserService;
import org.springframework.stereotype.Component;

/**
 * Диалог создания заказа: order:new → FSM, order:confirm → сохранение черновика,
 * order:cancel → сброс. Публикация заказа (переход DRAFT → PUBLISHED) — фаза 3.
 */
@Component
public class OrderDialogCallbackHandler implements CallbackHandler {

    private final DialogStateCache cache;
    private final UserService userService;
    private final OrderService orderService;

    public OrderDialogCallbackHandler(DialogStateCache cache, UserService userService, OrderService orderService) {
        this.cache = cache;
        this.userService = userService;
        this.orderService = orderService;
    }

    @Override
    public String prefix() {
        return "order";
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String[] parts = update.callbackData().split(":");
        if (parts.length != 2) {
            return OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
        }
        return switch (parts[1]) {
            case "new" -> startDialog(update);
            case "confirm" -> confirm(update);
            case "cancel" -> {
                cache.clearDialog(update.telegramUserId());
                yield OutgoingMessage.of(update.chatId(), "❌ Отменено. Основное меню — по команде /start");
            }
            default -> OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
        };
    }

    private OutgoingMessage startDialog(BotUpdate update) {
        cache.clearDialog(update.telegramUserId());
        cache.setState(update.telegramUserId(), DialogState.ORDER_ASK_TITLE);
        cache.setDraft(update.telegramUserId(), new OrderDraft(null, null, null));
        return OutgoingMessage.of(update.chatId(), "📝 Новое задание.\nНазвание (5–255 символов):");
    }

    private OutgoingMessage confirm(BotUpdate update) {
        OrderDraft draft = cache.draftOf(update.telegramUserId());
        if (draft == null || draft.title() == null || draft.description() == null || draft.price() == null) {
            return OutgoingMessage.of(update.chatId(), "Черновик пуст — начни заново через «Разместить задание».");
        }
        UserEntity user = userService.getOrCreate(update.telegramUserId(), update.username());
        orderService.createDraft(user, draft.title(), draft.description(), draft.price());
        cache.clearDialog(update.telegramUserId());
        return OutgoingMessage.of(update.chatId(),
                "✅ Задание сохранено (черновик).\nПубликация и отклики появятся в фазе 3.");
    }
}
