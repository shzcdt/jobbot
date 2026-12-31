package io.github.shzcdt.jobbot.domain.events;

/** Заказ отменён участником; executorTelegramId null, если исполнителя не было. */
public record OrderCancelledEvent(Long orderId, Long customerTelegramId, Long executorTelegramId) implements OrderEvent {
}
