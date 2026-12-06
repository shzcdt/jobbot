package io.github.shzcdt.jobbot.repository;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.UserEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    List<OrderEntity> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    List<OrderEntity> findByStatusOrderByCreatedAtDesc(OrderStatus status);

    List<OrderEntity> findByExecutorIdOrderByCreatedAtDesc(Long executorId);

    /** Публищованные заказы с истёкшим дедлайном отклика (джоба фазы 6 → EXPIRED). */
    @Query("SELECT o FROM OrderEntity o WHERE o.status = 'PUBLISHED' AND o.acceptDeadline < :now")
    List<OrderEntity> findExpired(@Param("now") java.time.Instant now);

    /** Сданные работы, не принятые в срок (джоба фазы 6 → авто-принятие). */
    @Query("SELECT o FROM OrderEntity o WHERE o.status = 'DELIVERED' AND o.autoApproveAt < :now")
    List<OrderEntity> findAutoApprovable(@Param("now") java.time.Instant now);

    /**
     * Атомарный захват заказа (architecture-map раздел 6): check-and-set одним UPDATE,
     * без блокировок. Возвращает 1 — захват удался, 0 — заказ уже занят/не опубликован.
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE OrderEntity o
            SET o.status = 'ASSIGNED', o.executor = :executor
            WHERE o.id = :orderId AND o.status = 'PUBLISHED'
            """)
    int capture(@Param("orderId") Long orderId, @Param("executor") UserEntity executor);

    /** Лента для исполнителя: опубликованные, не свои, без его отклика. */
    @Query("""
            SELECT o FROM OrderEntity o
            WHERE o.status = 'PUBLISHED'
              AND o.customer.id <> :executorId
              AND NOT EXISTS (SELECT r FROM OrderResponseEntity r
                              WHERE r.order.id = o.id AND r.executor.id = :executorId)
            ORDER BY o.createdAt DESC
            """)
    List<OrderEntity> findAvailableForExecutor(@Param("executorId") Long executorId);
}
