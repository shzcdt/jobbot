package io.github.shzcdt.jobbot.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderResponseEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.OrderResponseRepository;
import io.github.shzcdt.jobbot.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Фаза 1: чистый PostgreSQL → Flyway V1 → доменная схема и репозитории.
 * Проверяем: таблицы созданы, hibernate validate проходит (контекст поднимается),
 * round-trip через репозитории работает, уникальность отклика enforced БД.
 * Локально требует Docker (mvn verify); в CI — на каждый PR.
 */
@Testcontainers
@SpringBootTest
class DomainSchemaIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private UserRepository users;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private OrderResponseRepository responses;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void v1SchemaTablesExist() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);
        assertThat(tables).contains("users", "orders", "responses", "executor_profiles");
    }

    @Test
    void repositoryRoundTripAndUniqueResponseConstraint() {
        UserEntity customer = users.save(new UserEntity(111L, "customer_tg"));
        UserEntity executor = users.save(new UserEntity(222L, "executor_tg"));

        OrderEntity order = orders.save(
                new OrderEntity("Лаба по физике", "Оформить отчёт по механике", new BigDecimal("500.0000"), customer));
        assertThat(order.getId()).isNotNull();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.DRAFT);

        responses.saveAndFlush(new OrderResponseEntity(order, executor));
        assertThat(responses.existsByOrderIdAndExecutorId(order.getId(), executor.getId())).isTrue();

        // двойной отклик того же исполнителя на тот же заказ — нарушение unique-констрейнта
        assertThatThrownBy(() -> responses.saveAndFlush(new OrderResponseEntity(order, executor)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
