package io.github.shzcdt.jobbot.domain.events;

/**
 * Дедлайн отклика истёк без исполнителя (таймаут-джоба, фаза 6).
 * Эскроу-бронь возвращается заказчику (void).
 */
public record OrderExpiredEvent(Long orderId, Long customerTelegramId) implements OrderEvent {
}
