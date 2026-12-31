package io.github.shzcdt.jobbot.notification;

import io.github.shzcdt.jobbot.bot.TelegramPort;
import io.github.shzcdt.jobbot.domain.events.OrderEvent;
import io.github.shzcdt.jobbot.eventing.OrderEventMessage;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@ConditionalOnProperty(name = "jobbot.events.kafka-enabled", havingValue = "false", matchIfMissing = true)
class LocalNotificationListener {

    private final TelegramPort telegram;
    private final Clock clock;

    LocalNotificationListener(TelegramPort telegram, Clock clock) {
        this.telegram = telegram;
        this.clock = clock;
    }

    @TransactionalEventListener
    public void deliver(OrderEvent event) {
        NotificationMessages.render(OrderEventMessage.from(event, clock.instant())).forEach(telegram::send);
    }
}
