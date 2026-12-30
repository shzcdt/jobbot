package io.github.shzcdt.jobbot.repository;

import io.github.shzcdt.jobbot.domain.UserEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

    @Modifying
    @Query(value = """
            INSERT INTO users (telegram_id, username) VALUES (:telegramId, :username)
            ON CONFLICT (telegram_id) DO NOTHING
            """, nativeQuery = true)
    void registerIfAbsent(Long telegramId, String username);

    Optional<UserEntity> findByTelegramId(Long telegramId);
}
