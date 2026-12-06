package io.github.shzcdt.jobbot.wallet;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JournalEntryRepository extends JpaRepository<JournalEntryEntity, Long> {

    Optional<JournalEntryEntity> findByIdempotencyKey(String idempotencyKey);

    Optional<JournalEntryEntity> findByOrderIdAndIdempotencyKey(Long orderId, String key);

    /**
     * Атомарный guarded-флип статуса (ADR-0004 п.3, паттерн capture):
     * 1 строка — флип удался; 0 — entry не PENDING (уже финализирована).
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE JournalEntryEntity e
            SET e.status = :to
            WHERE e.id = :id AND e.status = 'PENDING'
            """)
    int flipStatus(@Param("id") Long id, @Param("to") JournalEntryStatus to);

    /**
     * available-баланс аккаунта (ADR-0004 п.7):
     * SUM(COMMITTED) + LEAST(SUM(PENDING), 0) — исходящие холды уменьшают,
     * входящие (ждущие commit) доступность не увеличивают.
     */
    @Query("""
            SELECT COALESCE(SUM(CASE WHEN e.status = 'COMMITTED' THEN p.amount
                                     WHEN e.status = 'PENDING' THEN LEAST(p.amount, 0)
                                     ELSE 0 END), 0)
            FROM PostingEntity p JOIN p.entry e
            WHERE p.account.id = :accountId
            """)
    BigDecimal availableBalance(@Param("accountId") Long accountId);
}
