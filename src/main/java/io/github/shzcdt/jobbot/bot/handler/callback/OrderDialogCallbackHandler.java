package io.github.shzcdt.jobbot.bot.handler.callback;

import io.github.shzcdt.jobbot.bot.InlineButton;
import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.handler.CallbackHandler;
import io.github.shzcdt.jobbot.bot.state.DialogState;
import io.github.shzcdt.jobbot.bot.state.DialogStateCache;
import io.github.shzcdt.jobbot.bot.state.DialogStateException;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.service.OrderLifecycleService;
import io.github.shzcdt.jobbot.service.OrderService;
import io.github.shzcdt.jobbot.service.UserService;
import io.github.shzcdt.jobbot.wallet.InsufficientFundsException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Все callback-действия по заказам, префикс "order":
 * - диалог создания: order:new, order:confirm:{uuid}, order:discard:{uuid}
 * - действия сделки: order:take:{id}, order:start:{id}, order:deliver:{id},
 *   order:approve:{id}, order:cancel:{id} (3 сегмента)
 *
 * Переходы статусов валидирует OrderLifecycleService; его IllegalStateException
 * (например «кто-то успел раньше») показывается пользователю как есть.
 */
@Component
public class OrderDialogCallbackHandler implements CallbackHandler {

    private final DialogStateCache cache;
    private final UserService userService;
    private final OrderService orderService;
    private final OrderLifecycleService lifecycleService;

    public OrderDialogCallbackHandler(DialogStateCache cache, UserService userService,
                                      OrderService orderService, OrderLifecycleService lifecycleService) {
        this.cache = cache;
        this.userService = userService;
        this.orderService = orderService;
        this.lifecycleService = lifecycleService;
    }

    @Override
    public String prefix() {
        return "order";
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String[] parts = update.callbackData().split(":");
        try {
            if (parts.length == 2) {
                return switch (parts[1]) {
                    case "new" -> startDialog(update);
                    case "confirm" -> throw DialogStateException.changed();
                    case "cancel" -> cancelDialog(update);
                    default -> unknown(update);
                };
            }
            if (parts.length == 3) {
                if ("confirm".equals(parts[1])) {
                    return confirm(update, UUID.fromString(parts[2]));
                }
                if ("discard".equals(parts[1])) {
                    return discard(update, UUID.fromString(parts[2]));
                }
                long orderId = Long.parseLong(parts[2]);
                UserEntity user = userService.getOrCreate(update.telegramUserId(), update.username());
                return switch (parts[1]) {
                    case "take" -> take(update, orderId, user);
                    case "start" -> started(update, orderId, user);
                    case "deliver" -> delivered(update, orderId, user);
                    case "approve" -> approved(update, orderId, user);
                    case "cancel" -> cancelled(update, orderId, user);
                    default -> unknown(update);
                };
            }
            return unknown(update);
        } catch (IllegalArgumentException e) {
            return unknown(update);
        } catch (IllegalStateException | InsufficientFundsException e) {
            return OutgoingMessage.of(update.chatId(), "🚫 " + e.getMessage());
        }
    }

    private OutgoingMessage startDialog(BotUpdate update) {
        cache.begin(update.telegramUserId());
        return OutgoingMessage.of(update.chatId(), "📝 Новое задание.\nНазвание (5–255 символов):");
    }

    private OutgoingMessage confirm(BotUpdate update, UUID flowId) {
        var dialog = cache.snapshot(update.telegramUserId());
        UserEntity user = userService.getOrCreate(update.telegramUserId(), update.username());
        if (dialog == null || dialog.state() != DialogState.ORDER_CONFIRM || !flowId.equals(dialog.flowId())) {
            if (orderService.findCreatedBy(user, flowId).filter(order -> order.getStatus() != OrderStatus.DRAFT).isEmpty()) {
                throw DialogStateException.changed();
            }
        } else {
            var draft = dialog.draft();
            orderService.createAndPublish(user, draft.title(), draft.description(), draft.price(), flowId);
            cache.compareAndSet(update.telegramUserId(), dialog, null);
        }
        return OutgoingMessage.withButtons(update.chatId(),
                "✅ Задание опубликовано! Исполнители увидят его в ленте.\n⏳ 24 часа на отклики.",
                List.of(List.of(new InlineButton("📚 Мои заказы", "menu:myorders"))));
    }

    private OutgoingMessage discard(BotUpdate update, UUID flowId) {
        var dialog = cache.require(update.telegramUserId(), DialogState.ORDER_CONFIRM);
        if (!flowId.equals(dialog.flowId()) || !cache.compareAndSet(update.telegramUserId(), dialog, null)) {
            throw DialogStateException.changed();
        }
        return OutgoingMessage.of(update.chatId(), "❌ Отменено. Основное меню — по команде /start");
    }

    private OutgoingMessage cancelDialog(BotUpdate update) {
        cache.clearDialog(update.telegramUserId());
        return OutgoingMessage.of(update.chatId(), "❌ Отменено. Основное меню — по команде /start");
    }

    private OutgoingMessage take(BotUpdate update, long orderId, UserEntity executor) {
        lifecycleService.capture(orderId, executor);
        return OutgoingMessage.withButtons(update.chatId(),
                "✅ Заказ #%d твой! Нажми «Начать», когда приступишь.".formatted(orderId),
                List.of(List.of(new InlineButton("🚀 Начать работу", "order:start:%d".formatted(orderId)))));
    }

    private OutgoingMessage started(BotUpdate update, long orderId, UserEntity executor) {
        lifecycleService.startWork(orderId, executor);
        return OutgoingMessage.withButtons(update.chatId(),
                "🚀 Работа по заказу #%d начата. Когда закончишь — жми «Сдать».".formatted(orderId),
                List.of(List.of(new InlineButton("📦 Сдать работу", "order:deliver:%d".formatted(orderId)))));
    }

    private OutgoingMessage delivered(BotUpdate update, long orderId, UserEntity executor) {
        lifecycleService.deliver(orderId, executor);
        return OutgoingMessage.of(update.chatId(),
                "📦 Работа по заказу #%d сдана! У заказчика 14 дней на проверку — или одобрит раньше.".formatted(orderId));
    }

    private OutgoingMessage approved(BotUpdate update, long orderId, UserEntity customer) {
        lifecycleService.approve(orderId, customer);
        return OutgoingMessage.of(update.chatId(),
                "✅ Работа по заказу #%d принята! Виртуальная выплата зачислена исполнителю.".formatted(orderId));
    }

    private OutgoingMessage cancelled(BotUpdate update, long orderId, UserEntity actor) {
        lifecycleService.cancel(orderId, actor, "отменено участником");
        return OutgoingMessage.of(update.chatId(), "❌ Заказ #%d отменён.".formatted(orderId));
    }

    private OutgoingMessage unknown(BotUpdate update) {
        return OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
    }
}
