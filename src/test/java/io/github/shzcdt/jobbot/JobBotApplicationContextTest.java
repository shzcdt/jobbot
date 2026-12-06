package io.github.shzcdt.jobbot;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.shzcdt.jobbot.repository.ExecutorProfileRepository;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.OrderResponseRepository;
import io.github.shzcdt.jobbot.repository.OrderStatusHistoryRepository;
import io.github.shzcdt.jobbot.repository.ReviewRepository;
import io.github.shzcdt.jobbot.repository.UserRepository;
import io.github.shzcdt.jobbot.wallet.AccountRepository;
import io.github.shzcdt.jobbot.wallet.JournalEntryRepository;
import io.github.shzcdt.jobbot.wallet.PostingRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;

/**
 * Smoke-тест: Spring-контекст поднимается без БД и без Docker
 * (позволяет гонять mvn test локально на любой машине).
 * Репозитории подменяются моками: их реальная работа проверяется в
 * DomainSchemaIT (Testcontainers, CI).
 */
@SpringBootTest(properties = {
        "telegrambots.enabled=false",
        "bot.token=",
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration"
})
class JobBotApplicationContextTest {

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private OrderRepository orderRepository;

    @MockitoBean
    private OrderResponseRepository orderResponseRepository;

    @MockitoBean
    private ExecutorProfileRepository executorProfileRepository;

    @MockitoBean
    private OrderStatusHistoryRepository orderStatusHistoryRepository;

    @MockitoBean
    private AccountRepository accountRepository;

    @MockitoBean
    private JournalEntryRepository journalEntryRepository;

    @MockitoBean
    private PostingRepository postingRepository;

    @MockitoBean
    private ReviewRepository reviewRepository;

    /** Для ShedLock-провайдера (SchedulingConfig); без БД — мок, джоба за время теста не стреляет. */
    @MockitoBean
    private javax.sql.DataSource dataSource;

    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoadsAndFacadeIsPresent() {
        assertThat(context.getBean(LongPollingUpdateConsumer.class)).isNotNull();
    }
}
