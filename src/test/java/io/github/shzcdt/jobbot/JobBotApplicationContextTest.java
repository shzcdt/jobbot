package io.github.shzcdt.jobbot;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;

/**
 * Smoke-тест Фазы 0: Spring-контекст поднимается без БД и без Docker
 * (это позволяет гонять mvn test локально на любой машине).
 * Полный контекст с PostgreSQL и накатом Flyway — FlywayMigrateIT (запускается в CI).
 */
@SpringBootTest(properties = {
        "telegrambots.enabled=false",
        "bot.token=",
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration"
})
class JobBotApplicationContextTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoadsAndFacadeIsPresent() {
        assertThat(context.getBean(LongPollingUpdateConsumer.class)).isNotNull();
    }
}
