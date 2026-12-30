package io.github.shzcdt.jobbot.domain.events;

import java.math.BigDecimal;

/** Опубликован заказ (после эскроу-холда). Публикуется в транзакции publish. */
public record OrderPublishedEvent(Long orderId, Long customerTelegramId, BigDecimal price) implements OrderEvent {
}
