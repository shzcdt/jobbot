package io.github.shzcdt.jobbot.domain.events;

public sealed interface OrderEvent permits OrderPublishedEvent, OrderTakenEvent,
        OrderDeliveredEvent, OrderCompletedEvent, OrderCancelledEvent, OrderExpiredEvent {

    Long orderId();

    Long customerTelegramId();
}
