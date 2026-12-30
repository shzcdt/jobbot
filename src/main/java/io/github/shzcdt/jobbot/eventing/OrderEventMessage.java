package io.github.shzcdt.jobbot.eventing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.shzcdt.jobbot.domain.events.OrderCancelledEvent;
import io.github.shzcdt.jobbot.domain.events.OrderCompletedEvent;
import io.github.shzcdt.jobbot.domain.events.OrderDeliveredEvent;
import io.github.shzcdt.jobbot.domain.events.OrderEvent;
import io.github.shzcdt.jobbot.domain.events.OrderExpiredEvent;
import io.github.shzcdt.jobbot.domain.events.OrderPublishedEvent;
import io.github.shzcdt.jobbot.domain.events.OrderTakenEvent;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Kafka schema v1. The source outbox assigns the event ID once. */
public record OrderEventMessage(int version, UUID eventId, Type type, Instant occurredAt,
                                Long orderId, Long customerTelegramId, Long executorTelegramId) {

    public OrderEventMessage {
        if (version != 1) {
            throw new IllegalArgumentException("Unsupported order event version: " + version);
        }
        Objects.requireNonNull(eventId);
        Objects.requireNonNull(type);
        Objects.requireNonNull(occurredAt);
        Objects.requireNonNull(orderId);
        Objects.requireNonNull(customerTelegramId);
        if (type == Type.TAKEN || type == Type.DELIVERED || type == Type.COMPLETED) {
            Objects.requireNonNull(executorTelegramId);
        }
    }

    public static OrderEventMessage from(OrderEvent event, Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        Type type = switch (event) {
            case OrderPublishedEvent ignored -> Type.PUBLISHED;
            case OrderTakenEvent ignored -> Type.TAKEN;
            case OrderDeliveredEvent ignored -> Type.DELIVERED;
            case OrderCompletedEvent ignored -> Type.COMPLETED;
            case OrderCancelledEvent ignored -> Type.CANCELLED;
            case OrderExpiredEvent ignored -> Type.EXPIRED;
        };
        Long executorId = switch (event) {
            case OrderTakenEvent taken -> taken.executorTelegramId();
            case OrderDeliveredEvent delivered -> delivered.executorTelegramId();
            case OrderCompletedEvent completed -> completed.executorTelegramId();
            case OrderCancelledEvent cancelled -> cancelled.executorTelegramId();
            default -> null;
        };
        return new OrderEventMessage(1, eventId, type, occurredAt, event.orderId(),
                event.customerTelegramId(), executorId);
    }

    public static OrderEventMessage deserialize(ObjectMapper mapper, String json) {
        try {
            return mapper.readValue(json, OrderEventMessage.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid order event", e);
        }
    }

    public enum Type {
        PUBLISHED, TAKEN, DELIVERED, COMPLETED, CANCELLED, EXPIRED
    }
}
