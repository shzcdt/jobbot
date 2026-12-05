package io.github.shzcdt.jobbot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.domain.UserRole;
import io.github.shzcdt.jobbot.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository users;

    @Test
    void createsNewUserWhenAbsent() {
        UserService service = new UserService(users);
        when(users.findByTelegramId(1L)).thenReturn(Optional.empty());
        when(users.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserEntity user = service.getOrCreate(1L, "ivan");

        assertThat(user.getTelegramId()).isEqualTo(1L);
        assertThat(user.getUsername()).isEqualTo("ivan");
        verify(users).save(any());
    }

    @Test
    void refreshesUsernameOfExistingUser() {
        UserService service = new UserService(users);
        UserEntity existing = new UserEntity(1L, "old_nick");
        when(users.findByTelegramId(1L)).thenReturn(Optional.of(existing));

        UserEntity user = service.getOrCreate(1L, "new_nick");

        assertThat(user.getUsername()).isEqualTo("new_nick");
        verify(users, never()).save(any());
    }

    @Test
    void setRoleUpdatesCurrentRole() {
        UserService service = new UserService(users);
        UserEntity existing = new UserEntity(1L, "ivan");
        when(users.findByTelegramId(1L)).thenReturn(Optional.of(existing));

        service.setRole(1L, "ivan", UserRole.EXECUTOR);

        assertThat(existing.getCurrentRole()).isEqualTo(UserRole.EXECUTOR);
    }
}
