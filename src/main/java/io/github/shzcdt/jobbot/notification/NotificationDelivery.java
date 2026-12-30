package io.github.shzcdt.jobbot.notification;

import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.TelegramPort;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = {"jobbot.events.kafka-enabled", "jobbot.events.consumer-enabled"}, havingValue = "true")
class NotificationDelivery {

    private final JdbcTemplate jdbc;
    private final TelegramPort telegram;
    private final MeterRegistry metrics;

    NotificationDelivery(JdbcTemplate jdbc, TelegramPort telegram, MeterRegistry metrics) {
        this.jdbc = jdbc;
        this.telegram = telegram;
        this.metrics = metrics;
    }

    /** One transaction per recipient, so partial delivery can be retried independently. */
    @Transactional
    public void deliver(UUID eventId, OutgoingMessage message) {
        int claimed = jdbc.update("""
                INSERT INTO notification_deliveries (event_id, chat_id) VALUES (?, ?)
                ON CONFLICT DO NOTHING
                """, eventId, message.chatId());
        if (claimed == 0) {
            metrics.counter("jobbot.notifications.duplicates").increment();
            return;
        }
        telegram.send(message);
        metrics.counter("jobbot.notifications.delivered").increment();
    }
}
