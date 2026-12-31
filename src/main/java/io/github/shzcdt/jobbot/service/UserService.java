package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.domain.UserRole;
import io.github.shzcdt.jobbot.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Пользователи: регистрация по telegram_id и смена роли.
 * Сервис свободен от Telegram-типов (ADR-0001 п.4) — принимает только id и username.
 */
@Service
public class UserService {

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    @Transactional
    public UserEntity getOrCreate(Long telegramId, String username) {
        return users.findByTelegramId(telegramId)
                .map(existing -> {
                    if (username != null && !username.equals(existing.getUsername())) {
                        existing.setUsername(username);
                    }
                    return existing;
                })
                .orElseGet(() -> {
                    users.registerIfAbsent(telegramId, username);
                    return users.findByTelegramId(telegramId).orElseThrow();
                });
    }

    @Transactional(readOnly = true)
    public java.util.Optional<UserEntity> findByTelegramId(Long telegramId) {
        return users.findByTelegramId(telegramId);
    }

    @Transactional
    public void setRole(Long telegramId, String username, UserRole role) {
        if (role == null || role == UserRole.ADMIN) {
            throw new OrderAccessException("Роль недоступна для самостоятельного выбора");
        }
        UserEntity user = getOrCreate(telegramId, username);
        if (user.isBlocked()) {
            throw new OrderAccessException("Пользователь заблокирован");
        }
        user.setCurrentRole(role);
    }
}
