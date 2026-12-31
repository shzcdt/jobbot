package io.github.shzcdt.jobbot.domain.events;

/** Сделка завершена: эскроу commit, выплата исполнителю. */
public record OrderCompletedEvent(Long orderId, Long customerTelegramId, Long executorTelegramId) implements OrderEvent {
}
