package io.github.shzcdt.jobbot.bot.handler.callback;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.handler.CallbackHandler;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.service.ReviewService;
import io.github.shzcdt.jobbot.service.UserService;
import org.springframework.stereotype.Component;

/**
 * Оценка сделки: callback "review:{orderId}:{rating}", rating 1..5 (ADR-0005 п.9).
 * Повторное нажатие — UNIQUE(order_id, author_id) → «Отзыв уже оставлен».
 */
@Component
public class ReviewCallbackHandler implements CallbackHandler {

    private final UserService userService;
    private final ReviewService reviewService;

    public ReviewCallbackHandler(UserService userService, ReviewService reviewService) {
        this.userService = userService;
        this.reviewService = reviewService;
    }

    @Override
    public String prefix() {
        return "review";
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        String[] parts = update.callbackData().split(":");
        if (parts.length != 3) {
            return OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
        }
        long orderId;
        int rating;
        try {
            orderId = Long.parseLong(parts[1]);
            rating = Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            return OutgoingMessage.of(update.chatId(), "🤔 Неизвестное действие");
        }
        UserEntity author = userService.getOrCreate(update.telegramUserId(), update.username());
        try {
            reviewService.submit(orderId, author, rating, null);
        } catch (ReviewService.AlreadyReviewedException e) {
            return OutgoingMessage.of(update.chatId(), "📌 " + e.getMessage());
        } catch (IllegalStateException | IllegalArgumentException e) {
            return OutgoingMessage.of(update.chatId(), "🚫 " + e.getMessage());
        }
        return OutgoingMessage.of(update.chatId(),
                "⭐ Спасибо! Оценка %d за заказ #%d сохранена.".formatted(rating, orderId));
    }
}
