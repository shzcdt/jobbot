package io.github.shzcdt.jobbot.it;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.UserRepository;
import io.github.shzcdt.jobbot.service.OrderLifecycleService;
import io.github.shzcdt.jobbot.service.OrderTimeoutJob;
import io.github.shzcdt.jobbot.wallet.WalletService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Таймаут-джоба на реальной БД (фаза 6): EXPIRED с возвратом эскроу и
 * авто-принятие с выплатой. Дедлайны сдвигаем в прошлое прямым SQL —
 * ждать 24 часа никто не будет.
 */
@Testcontainers
@SpringBootTest
class TimeoutJobIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private OrderTimeoutJob job;

    @Autowired
    private OrderLifecycleService lifecycle;

    @Autowired
    private UserRepository users;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private WalletService wallet;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void expiredOrderIsRefunded() {
        UserEntity customer = users.save(new UserEntity(1200L, "exp_customer"));
        UserEntity executor = users.save(new UserEntity(1201L, "exp_executor"));
        wallet.topUp(customer, new BigDecimal("300.0000"), "пополнение");

        OrderEntity order = orders.save(new OrderEntity(
                "Лаба", "Описание лабы", new BigDecimal("300.0000"), customer));
        lifecycle.publish(order, customer);
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo(BigDecimal.ZERO);

        // дедлайн в прошлое прямым SQL (включая минуты на границу таймзоны)
        jdbc.update("UPDATE orders SET accept_deadline = now() - interval '1 minute' WHERE id = ?",
                order.getId());

        job.processTimeouts();

        String status = jdbc.queryForObject(
                "SELECT status FROM orders WHERE id = ?", String.class, order.getId());
        assertThat(status).isEqualTo(OrderStatus.EXPIRED.name());
        // эскроу-бронь снята (void) — деньги вернулись заказчику
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo(new BigDecimal("300.0000"));
    }

    @Test
    void overdueDeliveryIsAutoApprovedAndPaid() {
        UserEntity customer = users.save(new UserEntity(1210L, "aa_customer"));
        UserEntity executor = users.save(new UserEntity(1211L, "aa_executor"));
        wallet.topUp(customer, new BigDecimal("500.0000"), "пополнение");

        OrderEntity order = orders.save(new OrderEntity(
                "КТ", "Подготовка к КТ", new BigDecimal("500.0000"), customer));
        lifecycle.publish(order, customer);
        lifecycle.capture(order.getId(), executor);
        lifecycle.startWork(order.getId(), executor);
        lifecycle.deliver(order.getId(), executor);

        jdbc.update("UPDATE orders SET auto_approve_at = now() - interval '1 minute' WHERE id = ?",
                order.getId());

        job.processTimeouts();

        String status = jdbc.queryForObject(
                "SELECT status FROM orders WHERE id = ?", String.class, order.getId());
        assertThat(status).isEqualTo(OrderStatus.COMPLETED.name());
        // выплата исполнителю прошла через эскроу commit
        assertThat(wallet.availableOf(executor)).isEqualByComparingTo(new BigDecimal("500.0000"));
    }
}
