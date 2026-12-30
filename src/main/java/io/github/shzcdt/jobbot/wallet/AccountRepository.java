package io.github.shzcdt.jobbot.wallet;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<AccountEntity, Long> {

    Optional<AccountEntity> findByKind(AccountKind kind);

    Optional<AccountEntity> findByOwnerId(Long ownerId);

    @Modifying
    @Query(value = """
            INSERT INTO accounts (owner_user_id, kind) VALUES (:ownerId, 'USER')
            ON CONFLICT (owner_user_id) WHERE kind = 'USER' DO NOTHING
            """, nativeQuery = true)
    void ensureUserAccount(@Param("ownerId") Long ownerId);

    /**
     * Пессимистичная блокировка аккаунта (ADR-0004 п.5): FOR UPDATE.
     * Сервис блокирует ВСЕ аккаунты проводки в отсортированном по id порядке —
     * единый порядок захвата исключает deadlock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM AccountEntity a WHERE a.id = :id")
    Optional<AccountEntity> findByIdForUpdate(@Param("id") Long id);
}
