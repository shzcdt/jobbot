package io.github.shzcdt.jobbot.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "orders", indexes = {
        @Index(name = "idx_orders_status", columnList = "status"),
        @Index(name = "idx_orders_customer_recent", columnList = "customer_id, created_at DESC, id DESC")
})
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    /** Всегда BigDecimal (ADR-0001 п.6); в БД NUMERIC(19,4), CHECK price >= 0. */
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal price;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.DRAFT;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", foreignKey = @ForeignKey(name = "fk_orders_customer"))
    private UserEntity customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "executor_id", foreignKey = @ForeignKey(name = "fk_orders_executor"))
    private UserEntity executor;

    /** Дедлайн принятия заказа (24ч после публикации; движет джоба таймаутов, фаза 6). */
    @Column(name = "accept_deadline")
    private Instant acceptDeadline;

    /** Авто-approve сданной работы (14 дней после DELIVERED, как у Upwork; фаза 6). */
    @Column(name = "auto_approve_at")
    private Instant autoApproveAt;

    @Column(name = "request_id", updatable = false)
    private UUID requestId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected OrderEntity() {
        // JPA
    }

    public OrderEntity(String title, String description, BigDecimal price, UserEntity customer) {
        this.title = title;
        this.description = description;
        this.price = price;
        this.customer = customer;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public UserEntity getCustomer() {
        return customer;
    }

    public UserEntity getExecutor() {
        return executor;
    }

    public void setExecutor(UserEntity executor) {
        this.executor = executor;
    }

    public Instant getAcceptDeadline() {
        return acceptDeadline;
    }

    public void setAcceptDeadline(Instant acceptDeadline) {
        this.acceptDeadline = acceptDeadline;
    }

    public Instant getAutoApproveAt() {
        return autoApproveAt;
    }

    public void setAutoApproveAt(Instant autoApproveAt) {
        this.autoApproveAt = autoApproveAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
