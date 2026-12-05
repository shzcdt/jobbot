package io.github.shzcdt.jobbot.bot;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Update;

class TelegramUpdateMapperTest {

    private final TelegramUpdateMapper mapper = new TelegramUpdateMapper();

    @Test
    void messageUpdateMapsAllFields() {
        BotUpdate mapped = mapper.map(TestUpdates.textUpdate(7, 42L, "привет")).orElseThrow();

        assertThat(mapped.updateId()).isEqualTo(7L);
        assertThat(mapped.chatId()).isEqualTo(42L);
        assertThat(mapped.telegramUserId()).isEqualTo(42L);
        assertThat(mapped.username()).isEqualTo("ivan");
        assertThat(mapped.text()).isEqualTo("привет");
        assertThat(mapped.callbackData()).isNull();
        assertThat(mapped.isCallback()).isFalse();
    }

    @Test
    void callbackUpdateMapsData() {
        BotUpdate mapped = mapper.map(TestUpdates.callbackUpdate(8, 42L, "order:new")).orElseThrow();

        assertThat(mapped.isCallback()).isTrue();
        assertThat(mapped.callbackData()).isEqualTo("order:new");
        assertThat(mapped.text()).isNull();
    }

    @Test
    void emptyAndForeignUpdatesAreSkipped() {
        assertThat(mapper.map(new Update())).isEmpty();
        assertThat(mapper.map(null)).isEmpty();
    }
}
