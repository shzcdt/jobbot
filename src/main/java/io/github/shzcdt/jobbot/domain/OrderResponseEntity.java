package io.github.shzcdt.jobbot.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * Отклик исполнителя на заказ. Имя OrderResponseEntity (а не ResponseEntity) —
 * чтобы не путать со spring.http.ResponseEntity; таблица responses.
 * Уникальность (order_id, executor_id) защищает от двойного отклика — уровень БД
 * (унаследовано из прототипа; см. ADR-0002).
 */
@Entity
@Table(name = "responses",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_response_executor_order",
                columnNames = {"order_id", "executor_id"}),
        indexes = @Index(name = "idx_responses_executor", columnList = "executor_id"))
public class OrderResponseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false, foreignKey = @ForeignKey(name = "fk_responses_order"))
    private OrderEntity order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "executor_id", nullable = false, foreignKey = @ForeignKey(name = "fk_responses_executor"))
    private UserEntity executor;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected OrderResponseEntity() {
        // JPA
    }

    public OrderResponseEntity(OrderEntity order, UserEntity executor) {
        this.order = order;
        this.executor = executor;
    }

    public Long getId() {
        return id;
    }

    public OrderEntity getOrder() {
        return order;
    }

    public UserEntity getExecutor() {
        return executor;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
