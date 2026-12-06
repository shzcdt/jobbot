package io.github.shzcdt.jobbot.wallet;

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
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Проводка леджера. amount со знаком: дебет < 0, кредит > 0; CHECK (amount <> 0) в БД.
 * Сумма проводок entry = 0 — deferred-триггер V4 + fail-fast сервиса (ADR-0004 п.9).
 * Immutable: не UPDATE, не DELETE (исправление = сторно-entry).
 */
@Entity
@Table(name = "postings", indexes = {
        @Index(name = "idx_postings_account_entry", columnList = "account_id, entry_id"),
        @Index(name = "idx_postings_entry", columnList = "entry_id")
})
public class PostingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entry_id", nullable = false, foreignKey = @ForeignKey(name = "fk_postings_entry"))
    private JournalEntryEntity entry;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id", nullable = false, foreignKey = @ForeignKey(name = "fk_postings_account"))
    private AccountEntity account;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PostingEntity() {
        // JPA
    }

    public PostingEntity(JournalEntryEntity entry, AccountEntity account, BigDecimal amount) {
        this.entry = entry;
        this.account = account;
        this.amount = amount;
    }

    public Long getId() {
        return id;
    }

    public Long getEntryId() {
        return entry.getId();
    }

    public AccountEntity getAccount() {
        return account;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
