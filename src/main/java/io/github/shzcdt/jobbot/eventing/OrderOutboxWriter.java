package io.github.shzcdt.jobbot.eventing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.shzcdt.jobbot.domain.events.OrderEvent;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "jobbot.events.kafka-enabled", havingValue = "true")
class OrderOutboxWriter {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final Clock clock;

    OrderOutboxWriter(JdbcTemplate jdbc, ObjectMapper mapper, Clock clock) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.clock = clock;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(OrderEvent event) {
        OrderEventMessage message = OrderEventMessage.from(event, clock.instant());
        try {
            jdbc.update("""
                    INSERT INTO order_outbox (event_id, order_id, payload) VALUES (?, ?, CAST(? AS jsonb))
                    """, message.eventId(), message.orderId(), mapper.writeValueAsString(message));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize order event", e);
        }
    }
}
