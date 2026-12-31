package io.github.shzcdt.jobbot.domain.events;

/** Исполнитель выиграл гонку и взял заказ (capture). */
public record OrderTakenEvent(Long orderId, Long customerTelegramId, Long executorTelegramId) implements OrderEvent {
}
