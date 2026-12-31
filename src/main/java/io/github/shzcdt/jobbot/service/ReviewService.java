package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.ReviewEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.ReviewRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Отзывы (ADR-0005 п.7): только на COMPLETED, двусторонность, рейтинг 1..5.
 * Дубли ловит UNIQUE(order_id, author_id) на уровне БД.
 */
@Service
public class ReviewService {

    private final OrderRepository orders;
    private final ReviewRepository reviews;

    public ReviewService(OrderRepository orders, ReviewRepository reviews) {
        this.orders = orders;
        this.reviews = reviews;
    }

    /**
     * @throws IllegalStateException сделка не завершена / автор — не участник
     * @throws AlreadyReviewedException автор уже оставил отзыв на эту сделку
     */
    @Transactional
    public ReviewEntity submit(Long orderId, UserEntity author, int rating, String body) {
        if (rating < 1 || rating > 5) {
            throw new IllegalArgumentException("Оценка должна быть от 1 до 5 звёзд");
        }
        OrderEntity order = orders.findForUpdate(orderId).orElseThrow(OrderNotFoundException::new);
        if (order.getStatus() != OrderStatus.COMPLETED) {
            throw new IllegalStateException("Отзыв можно оставить только на завершённый заказ");
        }

        UserEntity target = resolveTarget(order, author);
        var previous = reviews.findByOrderIdAndAuthorId(orderId, author.getId());
        if (previous.isPresent()) {
            ReviewEntity review = previous.get();
            if (review.getRating() == rating && java.util.Objects.equals(review.getBody(), body)) {
                return review;
            }
            throw new AlreadyReviewedException("Отзыв на этот заказ уже оставлен");
        }
        try {
            return reviews.save(new ReviewEntity(order, author, target, rating, body));
        } catch (DataIntegrityViolationException e) {
            throw new AlreadyReviewedException("Отзыв на этот заказ уже оставлен");
        }
    }

    /** Профиль: средний балл и число отзывов. */
    @Transactional(readOnly = true)
    public RatingSummary ratingOf(UserEntity user) {
        Double avg = reviews.averageRating(user.getId());
        long count = reviews.countByTargetId(user.getId());
        return new RatingSummary(avg == null ? 0.0 : avg, count);
    }

    private UserEntity resolveTarget(OrderEntity order, UserEntity author) {
        if (author == null || author.isBlocked()) {
            throw new OrderAccessException("Действие доступно только участнику сделки");
        }
        boolean isCustomer = order.getCustomer() != null
                && order.getCustomer().getTelegramId().equals(author.getTelegramId());
        boolean isExecutor = order.getExecutor() != null
                && order.getExecutor().getTelegramId().equals(author.getTelegramId());
        if (isCustomer) {
            return order.getExecutor();
        }
        if (isExecutor) {
            return order.getCustomer();
        }
        throw new OrderAccessException("Отзыв может оставить только участник сделки");
    }

    public record RatingSummary(double average, long count) {
    }

    public static class AlreadyReviewedException extends RuntimeException {
        public AlreadyReviewedException(String message) {
            super(message);
        }
    }
}
