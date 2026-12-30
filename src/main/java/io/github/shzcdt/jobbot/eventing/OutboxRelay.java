package io.github.shzcdt.jobbot.eventing;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "jobbot.events.kafka-enabled", havingValue = "true")
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final MeterRegistry metrics;
    private final String topic;

    OutboxRelay(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka, MeterRegistry metrics,
                @Value("${jobbot.events.topic:jobbot.orders.v1}") String topic) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.metrics = metrics;
        this.topic = topic;
    }

    /** Claims one aggregate head. Locks are held through the bounded broker acknowledgement. */
    @Transactional
    public boolean publishNext() {
        var due = jdbc.query("""
                SELECT pending.sequence, pending.order_id, pending.payload::text
                FROM order_outbox pending
                WHERE pending.published_at IS NULL AND pending.next_attempt_at <= now()
                AND NOT EXISTS (
                    SELECT 1 FROM order_outbox older WHERE older.order_id = pending.order_id
                    AND older.sequence < pending.sequence AND older.published_at IS NULL
                )
                ORDER BY pending.next_attempt_at, pending.sequence
                LIMIT 1 FOR UPDATE OF pending SKIP LOCKED
                """, (rs, row) -> new PendingEvent(rs.getLong(1), rs.getLong(2), rs.getString(3)));
        if (due.isEmpty()) {
            return false;
        }
        PendingEvent event = due.getFirst();
        try {
            kafka.send(topic, Long.toString(event.orderId()), event.payload()).get(8, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Outbox publication interrupted", e);
        } catch (ExecutionException | TimeoutException | org.apache.kafka.common.KafkaException
                 | org.springframework.kafka.KafkaException e) {
            jdbc.update("""
                    UPDATE order_outbox SET attempts = attempts + 1,
                        next_attempt_at = now() + make_interval(secs => LEAST(60, power(2, LEAST(attempts, 6))))
                    WHERE sequence = ?
                    """, event.sequence());
            metrics.counter("jobbot.outbox.retries").increment();
            log.warn("Kafka publication will retry for outbox row {} ({})",
                    event.sequence(), e.getClass().getSimpleName());
            return true;
        }
        jdbc.update("UPDATE order_outbox SET published_at = now() WHERE sequence = ?", event.sequence());
        metrics.counter("jobbot.outbox.published").increment();
        return true;
    }

    private record PendingEvent(long sequence, long orderId, String payload) {
    }
}
