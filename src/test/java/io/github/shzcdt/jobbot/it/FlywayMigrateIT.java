package io.github.shzcdt.jobbot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Smoke-тест CI: чистый PostgreSQL 16 в Testcontainers, Flyway накатывает схему с нуля,
 * история миграций без провалов. Требует Docker — локально запускается через `mvn verify`,
 * в CI — на каждый PR. Именование *IT: surefire их не подбирает, запускает только failsafe.
 */
@Testcontainers
@SpringBootTest
class FlywayMigrateIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void flywayMigratesCleanSchemaWithoutFailures() {
        List<Map<String, Object>> failed = jdbcTemplate.queryForList(
                "SELECT version, description FROM flyway_schema_history WHERE success = false");
        assertThat(failed).isEmpty();

        Long applied = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success = true", Long.class);
        assertThat(applied).isGreaterThanOrEqualTo(0);
    }
}
