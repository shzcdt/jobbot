package io.github.shzcdt.jobbot.api;

import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.service.OrderAccessException;
import io.github.shzcdt.jobbot.service.UserService;
import java.security.Principal;
import org.springframework.stereotype.Component;

@Component
class ApiActor {

    private final UserService users;

    ApiActor(UserService users) {
        this.users = users;
    }

    UserEntity member(Principal principal) {
        UserEntity user = users.getOrCreate(Long.valueOf(principal.getName()), null);
        return requireActive(user);
    }

    UserEntity existingMember(Long telegramId) {
        return requireActive(users.findByTelegramId(telegramId).orElseThrow(ResourceNotFoundException::new));
    }

    private UserEntity requireActive(UserEntity user) {
        if (user.isBlocked()) {
            throw new OrderAccessException("Пользователь заблокирован");
        }
        return user;
    }
}
