package io.github.shzcdt.jobbot.domain;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * Карта допустимых переходов статусов заказа (architecture-map раздел 4).
 * Один источник правды: сервисный слой обязан вызывать {@link #require}.
 *
 * DRAFT → PUBLISHED → ASSIGNED → IN_WORK → DELIVERED → COMPLETED
 * Отклонения: CANCELLED (до начала работы), EXPIRED (таймауты, фаза 6),
 * DISPUTED (спор до COMPLETED; разрешение споров — future work).
 */
public final class OrderTransitions {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = new EnumMap<>(Map.of(
            OrderStatus.DRAFT, Set.of(OrderStatus.PUBLISHED, OrderStatus.CANCELLED),
            OrderStatus.PUBLISHED, Set.of(OrderStatus.ASSIGNED, OrderStatus.EXPIRED, OrderStatus.CANCELLED),
            OrderStatus.ASSIGNED, Set.of(OrderStatus.IN_WORK, OrderStatus.DISPUTED, OrderStatus.CANCELLED),
            OrderStatus.IN_WORK, Set.of(OrderStatus.DELIVERED, OrderStatus.DISPUTED, OrderStatus.CANCELLED),
            OrderStatus.DELIVERED, Set.of(OrderStatus.COMPLETED, OrderStatus.DISPUTED),
            OrderStatus.COMPLETED, Set.of(),
            OrderStatus.CANCELLED, Set.of(),
            OrderStatus.EXPIRED, Set.of(),
            OrderStatus.DISPUTED, Set.of()));

    private OrderTransitions() {
    }

    public static boolean canTransition(OrderStatus from, OrderStatus to) {
        return ALLOWED.get(from).contains(to);
    }

    public static void require(OrderStatus from, OrderStatus to) {
        if (!canTransition(from, to)) {
            throw new BusinessConflictException("Недопустимый переход статуса: %s → %s".formatted(from, to));
        }
    }
}
