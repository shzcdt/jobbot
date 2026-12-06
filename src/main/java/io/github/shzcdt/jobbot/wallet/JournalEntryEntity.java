package io.github.shzcdt.jobbot.wallet;

import io.github.shzcdt.jobbot.domain.OrderEntity;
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

import java.time.Instant;

/**
 * Операция леджера: пополнение, hold (эскроу), commit, void.
 * Идемпотентность — idempotency_key UNIQUE (паттерн Stripe, ADR-0004 п.4).
 */
@Entity
@Table(name = "journal_entries", indexes = {
        @Index(name = "idx_journal_entries_order", columnList = "order_id"),
        @Index(name = "idx_journal_entries_status", columnList = "status")
})
public class JournalEntryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** NULL для пополнений вне сделок. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", foreignKey = @ForeignKey(name = "fk_journal_entries_order"))
    private OrderEntity order;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JournalEntryStatus status;

    @Column(length = 255)
    private String description;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected JournalEntryEntity() {
        // JPA
    }

    public JournalEntryEntity(OrderEntity order, String idempotencyKey,
                              JournalEntryStatus status, String description) {
        this.order = order;
        this.idempotencyKey = idempotencyKey;
        this.status = status;
        this.description = description;
    }

    public Long getId() {
        return id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public JournalEntryStatus getStatus() {
        return status;
    }

    /** Только guarded-флип PENDING→COMMITTED/VOIDED (ADR-0004 п.6, сервисный слой). */
    void setStatusForFlip(JournalEntryStatus status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public OrderEntity getOrder() {
        return order;
    }
}
