package io.github.shzcdt.jobbot.eventing;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = {"jobbot.events.kafka-enabled", "jobbot.events.relay-enabled"}, havingValue = "true")
class OutboxMetrics {

    @Bean
    MeterBinder outboxPendingRows(JdbcTemplate jdbc) {
        return registry -> Gauge.builder("jobbot.outbox.pending", jdbc, OutboxMetrics::pending)
                .description("Order events waiting for a Kafka acknowledgement")
                .register(registry);
    }

    private static double pending(JdbcTemplate jdbc) {
        try {
            Long count = jdbc.queryForObject("SELECT count(*) FROM order_outbox WHERE published_at IS NULL", Long.class);
            return count == null ? Double.NaN : count.doubleValue();
        } catch (DataAccessException e) {
            return Double.NaN;
        }
    }
}
