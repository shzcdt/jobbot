package io.github.shzcdt.jobbot.bot.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.service.OrderService;
import io.github.shzcdt.jobbot.service.UserService;
import io.github.shzcdt.jobbot.wallet.WalletService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@DirtiesContext
@SpringBootTest(properties = {
        "telegrambots.enabled=false",
        "bot.token=",
        "jobbot.dialog.redis-enabled=true",
        "jobbot.dialog.ttl=PT2S"
})
class RedisDialogStateIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", redis::getFirstMappedPort);
    }

    @Autowired private DialogStateCache dialogs;
    @Autowired private StringRedisTemplate redisTemplate;
    @Autowired private ObjectMapper mapper;
    @Autowired private UserService users;
    @Autowired private OrderService orders;
    @Autowired private WalletService wallet;

    @Test
    void snapshotIsSharedUpdatesAreAtomicAndExpiryRemovesDraft() {
        var anotherInstance = new RedisDialogStateCache(redisTemplate, mapper, Duration.ofSeconds(2));
        long userId = 1500L;
        dialogs.begin(userId);
        DialogSnapshot initial = anotherInstance.require(userId, DialogState.ORDER_ASK_TITLE);
        dialogs.advance(userId, initial, DialogState.ORDER_ASK_DESCRIPTION, initial.draft().withTitle("Test title"));
        assertThat(anotherInstance.compareAndSet(userId, initial, null)).isFalse();
        assertThat(anotherInstance.require(userId, DialogState.ORDER_ASK_DESCRIPTION).draft().title())
                .isEqualTo("Test title");
        assertThat(redisTemplate.getExpire("jobbot:dialog:v1:" + userId, TimeUnit.MILLISECONDS)).isPositive();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(anotherInstance.stateOf(userId)).isEqualTo(DialogState.MAIN_MENU);
            assertThat(dialogs.snapshot(userId)).isNull();
        });
    }

    @Test
    void redisOutageStopsDialogChangesButPostgresPublishesExactlyOneOrder() throws Exception {
        var customer = users.getOrCreate(1510L, "redis_test");
        wallet.topUp(customer, new BigDecimal("200"), "virtual");
        dialogs.begin(customer.getTelegramId());
        UUID flowId = dialogs.snapshot(customer.getTelegramId()).flowId();

        redis.getDockerClient().pauseContainerCmd(redis.getContainerId()).exec();
        try (var pool = Executors.newFixedThreadPool(2)) {
            assertThatThrownBy(() -> dialogs.begin(customer.getTelegramId()))
                    .isInstanceOf(DialogStateException.class).hasMessageContaining("временно недоступны");
            var barrier = new CyclicBarrier(2);
            java.util.concurrent.Callable<Long> publish = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return orders.createAndPublish(customer, "Redis outage", "Persistent order",
                        new BigDecimal("100"), flowId).getId();
            };
            var first = pool.submit(publish);
            var second = pool.submit(publish);
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
            assertThat(orders.findCreatedBy(customer, flowId).orElseThrow().getStatus())
                    .isEqualTo(OrderStatus.PUBLISHED);
            assertThat(wallet.availableOf(customer)).isEqualByComparingTo("100");
            assertThatThrownBy(() -> orders.createAndPublish(customer, "Different title", "Persistent order",
                    new BigDecimal("100"), flowId)).isInstanceOf(IllegalStateException.class);
        } finally {
            redis.getDockerClient().unpauseContainerCmd(redis.getContainerId()).exec();
        }
    }
}
