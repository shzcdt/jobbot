package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.OrderStatusHistoryEntity;
import io.github.shzcdt.jobbot.domain.OrderTransitions;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.OrderStatusHistoryRepository;
import io.github.shzcdt.jobbot.wallet.WalletService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Переходы статусов заказа: валидация по карте OrderTransitions, запись аудита
 * в той же транзакции (ADR-0003). Атомарный захват заказа — {@link #capture}.
 *
 * Деньги (эскроу hold→commit/void) интегрируются в фазе 4 тем же сервисом.
 */
@Service
public class OrderLifecycleService {

    public static final Duration ACCEPT_WINDOW = Duration.ofHours(24);
    public static final Duration AUTO_APPROVE_WINDOW = Duration.ofDays(14);

    private final OrderRepository orders;
    private final OrderStatusHistoryRepository history;
    private final Clock clock;
    private final WalletService wallet;

    public OrderLifecycleService(OrderRepository orders,
                                 OrderStatusHistoryRepository history,
                                 Clock clock,
                                 WalletService wallet) {
        this.orders = orders;
        this.history = history;
        this.clock = clock;
        this.wallet = wallet;
    }

    /** DRAFT → PUBLISHED: эскроу-холд цены (та же транзакция) + 24ч на отклик. */
    @Transactional
    public OrderEntity publish(OrderEntity order, UserEntity actor) {
        OrderStatus from = order.getStatus();
        OrderTransitions.require(from, OrderStatus.PUBLISHED);
        // Недостаточно средств → исключение откатывает и переход, и холд (ADR-0004 п.8)
        wallet.holdForOrder(order, order.getCustomer(), order.getPrice());
        order.setStatus(OrderStatus.PUBLISHED);
        order.setAcceptDeadline(Instant.now(clock).plus(ACCEPT_WINDOW));
        recordHistory(order, from, OrderStatus.PUBLISHED, actor, null);
        return orders.save(order);
    }

    /**
     * Атомарный захват заказа исполнителем: UPDATE ... WHERE status='PUBLISHED'
     * — «двое схватили один заказ» невозможен без блокировок (architecture-map раздел 6).
     *
     * @return обновлённый заказ
     * @throws IllegalStateException если заказ уже занят/не опубликован (гонка проиграна)
     */
    @Transactional
    public OrderEntity capture(Long orderId, UserEntity executor) {
        int updated = orders.capture(orderId, executor);
        if (updated == 0) {
            throw new IllegalStateException("Кто-то успел раньше тебя ⏳");
        }
        OrderEntity order = orders.findById(orderId).orElseThrow();
        recordHistory(order, OrderStatus.PUBLISHED, OrderStatus.ASSIGNED, executor, null);
        return order;
    }

    /** ASSIGNED → IN_WORK: исполнитель начал работу. */
    @Transactional
    public OrderEntity startWork(Long orderId, UserEntity actor) {
        OrderEntity order = orders.findById(orderId).orElseThrow();
        requireActor(order.getExecutor(), actor);
        OrderStatus from = order.getStatus();
        OrderTransitions.require(from, OrderStatus.IN_WORK);
        order.setStatus(OrderStatus.IN_WORK);
        recordHistory(order, from, OrderStatus.IN_WORK, actor, null);
        return orders.save(order);
    }

    /** IN_WORK → DELIVERED: исполнитель сдал работу, у заказчика 14 дней (авто-approve). */
    @Transactional
    public OrderEntity deliver(Long orderId, UserEntity actor) {
        OrderEntity order = orders.findById(orderId).orElseThrow();
        requireActor(order.getExecutor(), actor);
        OrderStatus from = order.getStatus();
        OrderTransitions.require(from, OrderStatus.DELIVERED);
        order.setStatus(OrderStatus.DELIVERED);
        order.setAutoApproveAt(Instant.now(clock).plus(AUTO_APPROVE_WINDOW));
        recordHistory(order, from, OrderStatus.DELIVERED, actor, null);
        return orders.save(order);
    }

    /** DELIVERED → COMPLETED: заказчик принял работу; эскроу commit → выплата исполнителю. */
    @Transactional
    public OrderEntity approve(Long orderId, UserEntity actor) {
        OrderEntity order = orders.findById(orderId).orElseThrow();
        requireActor(order.getCustomer(), actor);
        OrderStatus from = order.getStatus();
        OrderTransitions.require(from, OrderStatus.COMPLETED);
        order.setStatus(OrderStatus.COMPLETED);
        wallet.commitOrder(order, order.getExecutor(), order.getPrice());
        recordHistory(order, from, OrderStatus.COMPLETED, actor, null);
        return orders.save(order);
    }

    /** Отмена заказа участником; эскроу-бронь возвращается заказчику (void). */
    @Transactional
    public OrderEntity cancel(Long orderId, UserEntity actor, String reason) {
        OrderEntity order = orders.findById(orderId).orElseThrow();
        OrderStatus from = order.getStatus();
        OrderTransitions.require(from, OrderStatus.CANCELLED);
        order.setStatus(OrderStatus.CANCELLED);
        wallet.voidOrder(order.getId());
        recordHistory(order, from, OrderStatus.CANCELLED, actor, reason);
        return orders.save(order);
    }

    private void requireActor(UserEntity expected, UserEntity actual) {
        // сравнение по telegram id: он неизменяем и всегда задан (в отличие от суррогатного PK)
        if (expected == null || actual == null
                || !java.util.Objects.equals(expected.getTelegramId(), actual.getTelegramId())) {
            throw new IllegalStateException("Действие доступно только участнику сделки");
        }
    }

    private void recordHistory(OrderEntity order, OrderStatus from, OrderStatus to,
                               UserEntity actor, String reason) {
        history.save(new OrderStatusHistoryEntity(order, from, to, actor, reason));
    }
}
