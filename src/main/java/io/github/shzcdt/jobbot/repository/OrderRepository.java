package io.github.shzcdt.jobbot.repository;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    Slice<OrderEntity> findByCustomerIdOrderByCreatedAtDescIdDesc(Long customerId, Pageable page);

    Slice<OrderEntity> findByExecutorIdOrderByCreatedAtDescIdDesc(Long executorId, Pageable page);

    @Query("""
            SELECT o.id FROM OrderEntity o WHERE o.status = 'PUBLISHED' AND o.acceptDeadline <= :now
            ORDER BY o.acceptDeadline, o.id
            """)
    List<Long> findExpired(@Param("now") java.time.Instant now, Pageable page);

    @Query("""
            SELECT o.id FROM OrderEntity o WHERE o.status = 'DELIVERED' AND o.autoApproveAt <= :now
            ORDER BY o.autoApproveAt, o.id
            """)
    List<Long> findAutoApprovable(@Param("now") java.time.Instant now, Pageable page);

    Optional<OrderEntity> findByCustomerIdAndRequestId(Long customerId, UUID requestId);

    @Modifying
    @Query(value = """
            INSERT INTO orders (customer_id, request_id, title, description, price)
            VALUES (:customerId, :requestId, :title, :description, :price)
            ON CONFLICT (customer_id, request_id) DO NOTHING
            """, nativeQuery = true)
    void insertDraft(Long customerId, UUID requestId, String title, String description, BigDecimal price);

    @Query("""
            SELECT o FROM OrderEntity o WHERE o.id = :id AND (
                o.customer.id = :userId OR o.executor.id = :userId
                OR (o.status = 'PUBLISHED' AND o.acceptDeadline > :now)
            )
            """)
    Optional<OrderEntity> findVisible(Long id, Long userId, java.time.Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderEntity o WHERE o.id = :id")
    Optional<OrderEntity> findForUpdate(@Param("id") Long id);

    /** Лента для исполнителя: опубликованные, не свои, без его отклика. */
    @Query("""
            SELECT o FROM OrderEntity o
            WHERE o.status = 'PUBLISHED'
              AND o.acceptDeadline > :now
              AND o.customer.id <> :executorId
              AND NOT EXISTS (SELECT r FROM OrderResponseEntity r
                              WHERE r.order.id = o.id AND r.executor.id = :executorId)
            ORDER BY o.createdAt DESC, o.id DESC
            """)
    Slice<OrderEntity> findAvailableForExecutor(Long executorId, java.time.Instant now, Pageable page);
}
