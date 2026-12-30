package io.github.shzcdt.jobbot.bot.handler.callback;

import io.github.shzcdt.jobbot.bot.InlineButton;
import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.handler.CallbackHandler;
import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.service.OrderQueryService;
import io.github.shzcdt.jobbot.service.ReviewService;
import io.github.shzcdt.jobbot.service.UserService;
import io.github.shzcdt.jobbot.wallet.WalletService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Витрины меню: лента доступных заказов (исполнителю), мои заказы, мои работы, профиль.
 * Максимум 5 позиций в сообщении — читаемость важнее полноты.
 */
@Component
public class MenuCallbackHandler implements CallbackHandler {

    private static final int LIMIT = 5;
    private static final PageRequest FIRST_PAGE = PageRequest.of(0, LIMIT);

    private final OrderQueryService orderQueryService;
    private final UserService userService;
    private final WalletService walletService;
    private final ReviewService reviewService;

    public MenuCallbackHandler(OrderQueryService orderQueryService, UserService userService,
                               WalletService walletService, ReviewService reviewService) {
        this.orderQueryService = orderQueryService;
        this.userService = userService;
        this.walletService = walletService;
        this.reviewService = reviewService;
    }

    @Override
    public String prefix() {
        return "menu";
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String[] parts = update.callbackData().split(":");
        if (parts.length != 2) {
            return OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
        }
        return switch (parts[1]) {
            case "find" -> availableOrders(update);
            case "myorders" -> myOrders(update);
            case "myjobs" -> myJobs(update);
            case "profile" -> profile(update);
            default -> OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
        };
    }

    /** Профиль: баланс кошелька + рейтинг исполнителя/заказчика (ADR-0005 п.8). */
    private OutgoingMessage profile(BotUpdate update) {
        UserEntity user = userService.getOrCreate(update.telegramUserId(), update.username());
        BigDecimal balance = walletService.availableOf(user);
        ReviewService.RatingSummary rating = reviewService.ratingOf(user);
        String ratingText = rating.count() == 0
                ? "нет отзывов"
                : "%.1f ★ (%d отз.)".formatted(rating.average(), rating.count());
        return OutgoingMessage.of(update.chatId(),
                "👤 Профиль\n💰 Баланс: %s ₽\n⭐ Рейтинг: %s".formatted(balance.toPlainString(), ratingText));
    }

    private OutgoingMessage availableOrders(BotUpdate update) {
        List<OrderEntity> available = orderQueryService.availableForExecutor(userService.getOrCreate(update.telegramUserId(), update.username()).getId(), FIRST_PAGE);
        if (available.isEmpty()) {
            return OutgoingMessage.of(update.chatId(), "📭 Доступных заказов пока нет. Загляни позже.");
        }
        List<List<InlineButton>> buttons = new ArrayList<>();
        StringBuilder text = new StringBuilder("🛠 Доступные заказы (до %d шт.):\n\n".formatted(LIMIT));
        available.forEach(order -> {
            text.append("#%d  %s — %s ₽\n".formatted(order.getId(), order.getTitle(), order.getPrice().toPlainString()));
            buttons.add(List.of(new InlineButton("Взять #%d".formatted(order.getId()), "order:take:%d".formatted(order.getId()))));
        });
        return OutgoingMessage.withButtons(update.chatId(), text.toString().trim(), buttons);
    }

    private OutgoingMessage myOrders(BotUpdate update) {
        List<OrderEntity> orders = orderQueryService.ordersOfCustomer(userService.getOrCreate(update.telegramUserId(), update.username()).getId(), FIRST_PAGE);
        if (orders.isEmpty()) {
            return OutgoingMessage.of(update.chatId(), "📭 Ты ещё не размещал заказов. «➕ Разместить задание» в меню.");
        }
        List<List<InlineButton>> buttons = new ArrayList<>();
        StringBuilder text = new StringBuilder("📋 Твои заказы:\n\n");
        orders.forEach(order -> {
            text.append("#%d [%s] %s — %s ₽\n".formatted(
                    order.getId(), ruStatus(order.getStatus()), order.getTitle(), order.getPrice().toPlainString()));
            List<InlineButton> row = new ArrayList<>();
            if (order.getStatus() == io.github.shzcdt.jobbot.domain.OrderStatus.DELIVERED) {
                row.add(new InlineButton("✅ Принять #%d".formatted(order.getId()), "order:approve:%d".formatted(order.getId())));
            }
            if (order.getStatus() == io.github.shzcdt.jobbot.domain.OrderStatus.PUBLISHED
                    || order.getStatus() == io.github.shzcdt.jobbot.domain.OrderStatus.DRAFT
                    || order.getStatus() == io.github.shzcdt.jobbot.domain.OrderStatus.ASSIGNED
                    || order.getStatus() == io.github.shzcdt.jobbot.domain.OrderStatus.IN_WORK) {
                row.add(new InlineButton("❌ Отменить #%d".formatted(order.getId()), "order:cancel:%d".formatted(order.getId())));
            }
            if (!row.isEmpty()) {
                buttons.add(row);
            }
        });
        return OutgoingMessage.withButtons(update.chatId(), text.toString().trim(), buttons);
    }

    private OutgoingMessage myJobs(BotUpdate update) {
        List<OrderEntity> jobs = orderQueryService.jobsOfExecutor(userService.getOrCreate(update.telegramUserId(), update.username()).getId(), FIRST_PAGE);
        if (jobs.isEmpty()) {
            return OutgoingMessage.of(update.chatId(), "📭 У тебя ещё нет заказов в работе. Загляни в «🛠 Найти заказ».");
        }
        List<List<InlineButton>> buttons = new ArrayList<>();
        StringBuilder text = new StringBuilder("🧰 Твои работы:\n\n");
        jobs.forEach(order -> {
            text.append("#%d [%s] %s — %s ₽\n".formatted(
                    order.getId(), ruStatus(order.getStatus()), order.getTitle(), order.getPrice().toPlainString()));
            List<InlineButton> row = new ArrayList<>();
            if (order.getStatus() == io.github.shzcdt.jobbot.domain.OrderStatus.ASSIGNED) {
                row.add(new InlineButton("🚀 Начать #%d".formatted(order.getId()), "order:start:%d".formatted(order.getId())));
            }
            if (order.getStatus() == io.github.shzcdt.jobbot.domain.OrderStatus.IN_WORK) {
                row.add(new InlineButton("📦 Сдать #%d".formatted(order.getId()), "order:deliver:%d".formatted(order.getId())));
            }
            if (!row.isEmpty()) {
                buttons.add(row);
            }
        });
        return OutgoingMessage.withButtons(update.chatId(), text.toString().trim(), buttons);
    }

    private String ruStatus(io.github.shzcdt.jobbot.domain.OrderStatus status) {
        return switch (status) {
            case DRAFT -> "📝 черновик";
            case PUBLISHED -> "🟢 опубликован";
            case ASSIGNED -> "🤝 взят";
            case IN_WORK -> "🚧 в работе";
            case DELIVERED -> "📦 сдан";
            case COMPLETED -> "✅ завершён";
            case CANCELLED -> "❌ отменён";
            case EXPIRED -> "⌛ истёк";
            case DISPUTED -> "⚠️ спор";
        };
    }
}
