package io.github.shzcdt.jobbot.it;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.OrderStatusHistoryRepository;
import io.github.shzcdt.jobbot.repository.UserRepository;
import io.github.shzcdt.jobbot.service.OrderLifecycleService;
import java.math.BigDecimal;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Ключевой интеграционный тест Фазы 3 (architecture-map раздел 6):
 * два исполнителя одновременно захватывают один опубликованный заказ —
 * ровно один побеждает, второй получает IllegalStateException. Реальная БД,
 * реальные транзакции, настоящая гонка.
 */
@Testcontainers
@SpringBootTest
class CaptureRaceIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private OrderLifecycleService lifecycle;

    @Autowired
    private UserRepository users;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private OrderStatusHistoryRepository history;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private io.github.shzcdt.jobbot.wallet.WalletService wallet;

    @Test
    void twoExecutorsGrabOneOrderExactlyOneWins() throws Exception {
        UserEntity customer = users.save(new UserEntity(900L, "race_customer"));
        UserEntity executor1 = users.save(new UserEntity(901L, "race_executor_1"));
        UserEntity executor2 = users.save(new UserEntity(902L, "race_executor_2"));
        // у заказчика должны быть деньги на эскроу-холд (фаза 4)
        wallet.topUp(customer, new BigDecimal("1000.0000"), "пополнение для гонки");

        OrderEntity order = orders.save(new OrderEntity(
                "Лаба по физике", "Оформить отчёт по механике", new BigDecimal("500.0000"), customer));
        lifecycle.publish(order, customer);

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = pool.submit(grabber(barrier, order.getId(), executor1));
            Future<Boolean> second = pool.submit(grabber(barrier, order.getId(), executor2));

            int wins = (first.get(10, TimeUnit.SECONDS) ? 1 : 0) + (second.get(10, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(wins).as("ровно один исполнитель должен победить в гонке").isEqualTo(1);

            // executor — LAZY-прокси вне сессии: читаем победителя прямым SQL
            Long winnerTelegramId = jdbc.queryForObject(
                    "SELECT u.telegram_id FROM orders o JOIN users u ON u.id = o.executor_id WHERE o.id = ?",
                    Long.class, order.getId());
            assertThat(winnerTelegramId).isIn(executor1.getTelegramId(), executor2.getTelegramId());
            String status = jdbc.queryForObject(
                    "SELECT status FROM orders WHERE id = ?", String.class, order.getId());
            assertThat(status).isEqualTo(OrderStatus.ASSIGNED.name());

            // история: DRAFT→PUBLISHED (publish) + PUBLISHED→ASSIGNED (выигравший capture)
            assertThat(history.findByOrderId(order.getId()))
                    .extracting(h -> h.getFromStatus() + "->" + h.getToStatus())
                    .containsExactly("DRAFT->PUBLISHED", "PUBLISHED->ASSIGNED");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentDeliveryAndCancellationHaveOneWinner() throws Exception {
        UserEntity customer = users.save(new UserEntity(910L, "cancel_customer"));
        UserEntity executor = users.save(new UserEntity(911L, "deliver_executor"));
        wallet.topUp(customer, new BigDecimal("100"), "virtual");
        OrderEntity order = orders.save(new OrderEntity("Delivery race", "Description",
                new BigDecimal("100"), customer));
        lifecycle.publish(order, customer);
        lifecycle.capture(order.getId(), executor);
        lifecycle.startWork(order.getId(), executor);

        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var delivery = pool.submit(compete(barrier, () -> lifecycle.deliver(order.getId(), executor)));
            var cancel = pool.submit(compete(barrier, () -> lifecycle.cancel(order.getId(), customer, null)));
            assertThat(delivery.get(10, TimeUnit.SECONDS)).isNotEqualTo(cancel.get(10, TimeUnit.SECONDS));
        }
        OrderStatus status = orders.findById(order.getId()).orElseThrow().getStatus();
        assertThat(status).isIn(OrderStatus.DELIVERED, OrderStatus.CANCELLED);
        assertThat(history.findByOrderId(order.getId())).hasSize(4);
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo(
                status == OrderStatus.CANCELLED ? "100" : "0");
    }

    private Callable<Boolean> compete(CyclicBarrier barrier, Runnable action) {
        return () -> {
            barrier.await(5, TimeUnit.SECONDS);
            try {
                action.run();
                return true;
            } catch (IllegalStateException e) {
                return false;
            }
        };
    }

    private Callable<Boolean> grabber(CyclicBarrier barrier, Long orderId, UserEntity executor) {
        return compete(barrier, () -> lifecycle.capture(orderId, executor));
    }
}
