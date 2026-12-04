package io.github.shzcdt.jobbot.bot;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.meta.api.objects.Update;

/**
 * Единственная точка входа обновлений Telegram (паттерн фасада: architecture-map, раздел 2).
 *
 * Фаза 0: приём и логирование. Фаза 2: маппинг Update в собственный DTO
 * (типы org.telegram.* не покидают пакет bot/) и роутинг по состояниям диалога и callback-префиксам.
 */
@Component
public class TelegramFacade implements LongPollingUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(TelegramFacade.class);

    @Override
    public void consume(List<Update> updates) {
        for (Update update : updates) {
            log.info("Received update #{}", update.getUpdateId());
            // TODO(phase-2): route by dialog state / callback prefix
        }
    }
}
