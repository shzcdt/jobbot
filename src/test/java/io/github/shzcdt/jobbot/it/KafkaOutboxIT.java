package io.github.shzcdt.jobbot.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import io.github.shzcdt.jobbot.bot.TelegramPort;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.eventing.OutboxRelay;
import io.github.shzcdt.jobbot.repository.UserRepository;
import io.github.shzcdt.jobbot.service.OrderLifecycleService;
import io.github.shzcdt.jobbot.service.OrderService;
import io.github.shzcdt.jobbot.wallet.WalletService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

@Testcontainers
@DirtiesContext
@SpringBootTest(properties = {
        "telegrambots.enabled=false",
        "bot.token=",
        "jobbot.orders.timeout-enabled=false",
        "jobbot.events.kafka-enabled=true",
        "jobbot.events.consumer-enabled=true",
        "jobbot.events.relay-enabled=false",
        "jobbot.events.topic=jobbot.it.orders"
})
class KafkaOutboxIT {

    private static final String TOPIC = "jobbot.it.orders";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.1.1")
            .withEnv("KAFKA_HEAP_OPTS", "-Xms128m -Xmx384m");

    @DynamicPropertySource
    static void kafkaProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private UserRepository users;
    @Autowired private WalletService wallet;
    @Autowired private OrderService orders;
    @Autowired private OrderLifecycleService lifecycle;
    @Autowired private OutboxRelay relay;
    @Autowired private KafkaTemplate<String, String> producer;
    @MockitoBean private TelegramPort telegram;

    @Test
    void rollbackDoesNotLeakEventAndKafkaOutageKeepsCommittedEventForRetry() throws Exception {
        UserEntity customer = users.save(new UserEntity(1310L, "outbox_customer"));
        wallet.topUp(customer, new BigDecimal("200"), "virtual");
        var order = orders.createDraft(customer, "Outbox", "Rollback and retry", new BigDecimal("100"));

        tx.executeWithoutResult(status -> {
            lifecycle.publish(order, customer);
            assertThat(outboxCount(order.getId())).isEqualTo(1);
            status.setRollbackOnly();
        });
        assertThat(outboxCount(order.getId())).isZero();
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo("200");

        lifecycle.publish(order, customer);
        assertThat(outboxCount(order.getId())).isEqualTo(1);
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo("100");

        kafka.getDockerClient().pauseContainerCmd(kafka.getContainerId()).exec();
        try {
            assertThat(relay.publishNext()).isTrue();
            assertThat(jdbc.queryForObject("""
                    SELECT attempts FROM order_outbox WHERE order_id = ? AND published_at IS NULL
                    """, Integer.class, order.getId())).isEqualTo(1);
        } finally {
            kafka.getDockerClient().unpauseContainerCmd(kafka.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            relay.publishNext();
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM order_outbox WHERE order_id = ? AND published_at IS NOT NULL
                    """, Long.class, order.getId())).isEqualTo(1);
        });
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(deliveryCount(order.getId())).isEqualTo(1));

        String payload = jdbc.queryForObject("SELECT payload::text FROM order_outbox WHERE order_id = ?",
                String.class, order.getId());
        producer.send(TOPIC, order.getId().toString(), payload).get(10, TimeUnit.SECONDS);
        String marker = event(UUID.randomUUID(), 9991L);
        producer.send(TOPIC, order.getId().toString(), marker).get(10, TimeUnit.SECONDS);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                verify(telegram).send(argThat(message -> message.chatId() == 9991L)));
        verify(telegram, times(1)).send(argThat(message -> message.chatId().equals(customer.getTelegramId())));
        assertThat(deliveryCount(order.getId())).isEqualTo(1);
    }

    @Test
    void exhaustedRetriesReachDltWithoutMarkingDeliveryDone() throws Exception {
        UUID eventId = UUID.randomUUID();
        long chatId = 1320;
        String payload = event(eventId, chatId);
        doThrow(new IllegalStateException("test transport unavailable")).when(telegram)
                .send(argThat(message -> message.chatId() == chatId));
        try (var consumer = new KafkaConsumer<String, String>(Map.of(
                "bootstrap.servers", kafka.getBootstrapServers(),
                "group.id", "assert-dlt-" + eventId,
                "auto.offset.reset", "earliest",
                "key.deserializer", StringDeserializer.class,
                "value.deserializer", StringDeserializer.class))) {
            consumer.subscribe(java.util.List.of(TOPIC + ".DLT"));
            producer.send(TOPIC, Long.toString(chatId), payload).get(10, TimeUnit.SECONDS);
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            boolean found = false;
            while (!found && System.nanoTime() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(300))) {
                    found |= payload.equals(record.value());
                }
            }
            assertThat(found).as("failed notification in DLT").isTrue();
        }
        verify(telegram, times(4)).send(argThat(message -> message.chatId() == chatId));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_deliveries WHERE event_id = ?",
                Long.class, eventId)).isZero();
    }

    private long outboxCount(long orderId) {
        return jdbc.queryForObject("SELECT count(*) FROM order_outbox WHERE order_id = ?", Long.class, orderId);
    }

    private long deliveryCount(long orderId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_deliveries d
                JOIN order_outbox o ON o.event_id = d.event_id WHERE o.order_id = ?
                """, Long.class, orderId);
    }

    private String event(UUID id, long chat) {
        return """
                {"version":1,"eventId":"%s","type":"PUBLISHED","occurredAt":"2026-01-01T00:00:00Z",
                 "orderId":1,"customerTelegramId":%d}
                """.formatted(id, chat);
    }
}
