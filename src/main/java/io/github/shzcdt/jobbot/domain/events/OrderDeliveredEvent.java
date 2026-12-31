package io.github.shzcdt.jobbot.domain.events;

/** Исполнитель сдал работу; у заказчика 14 дней (авто-approve). */
public record OrderDeliveredEvent(Long orderId, Long customerTelegramId, Long executorTelegramId) implements OrderEvent {
}
