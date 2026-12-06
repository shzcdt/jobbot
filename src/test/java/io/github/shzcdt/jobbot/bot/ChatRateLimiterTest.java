package io.github.shzcdt.jobbot.bot;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Update;

class ChatRateLimiterTest {

    private final ChatRateLimiter limiter = new ChatRateLimiter(2, Duration.ofSeconds(10));

    private BotUpdate update(long chatId) {
        Update u = TestUpdates.textUpdate(1, chatId, "hi");
        return new TelegramUpdateMapper().map(u).orElseThrow();
    }

    @Test
    void allowsUpToCapacityThenRejects() {
        assertThat(limiter.allows(update(1L))).isTrue();
        assertThat(limiter.allows(update(1L))).isTrue();
        assertThat(limiter.allows(update(1L))).as("третья команда подряд за период — флуд").isFalse();
    }

    @Test
    void bucketsArePerChat() {
        assertThat(limiter.allows(update(1L))).isTrue();
        assertThat(limiter.allows(update(1L))).isTrue();
        assertThat(limiter.allows(update(2L))).as("другой чат — свой bucket").isTrue();
    }
}
