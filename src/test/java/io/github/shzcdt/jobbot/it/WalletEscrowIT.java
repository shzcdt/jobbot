package io.github.shzcdt.jobbot.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.UserRepository;
import io.github.shzcdt.jobbot.service.OrderLifecycleService;
import io.github.shzcdt.jobbot.wallet.InsufficientFundsException;
import io.github.shzcdt.jobbot.wallet.JournalEntryEntity;
import io.github.shzcdt.jobbot.wallet.JournalEntryRepository;
import io.github.shzcdt.jobbot.wallet.JournalEntryStatus;
import io.github.shzcdt.jobbot.wallet.WalletService;
import java.math.BigDecimal;
import java.util.List;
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
 * Интеграционные тесты кошелька по ADR-0004 (Последствия): полный эскроу-цикл,
 * идемпотентность, атомарность publish при нехватке средств, гонка холдов.
 */
@Testcontainers
@SpringBootTest
class WalletEscrowIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private WalletService wallet;

    @Autowired
    private OrderLifecycleService lifecycle;

    @Autowired
    private UserRepository users;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private JournalEntryRepository entries;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void fullEscrowCycleHoldCommitVoid() {
        UserEntity customer = users.save(new UserEntity(1000L, "esc_customer"));
        UserEntity executor = users.save(new UserEntity(1001L, "esc_executor"));
        wallet.topUp(customer, new BigDecimal("1000.0000"), "пополнение");

        // publish → hold: available уменьшился, деньги в ESCROW (PENDING)
        OrderEntity order = orders.save(new OrderEntity(
                "Лаба", "Описание лабы", new BigDecimal("300.0000"), customer));
        lifecycle.publish(order, customer);
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo(new BigDecimal("700.0000"));

        // capture → deliver → approve: commit, деньги у исполнителя, ESCROW netto 0
        lifecycle.capture(order.getId(), executor);
        lifecycle.startWork(order.getId(), executor);
        lifecycle.deliver(order.getId(), executor);
        lifecycle.approve(order.getId(), customer);

        assertThat(wallet.availableOf(executor)).isEqualByComparingTo(new BigDecimal("300.0000"));
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo(new BigDecimal("700.0000"));
        BigDecimal escrowNetto = jdbc.queryForObject(
                "SELECT COALESCE(SUM(CASE WHEN e.status='COMMITTED' THEN p.amount ELSE 0 END), 0) "
                        + "FROM postings p JOIN journal_entries e ON e.id = p.entry_id "
                        + "JOIN accounts a ON a.id = p.account_id WHERE a.kind = 'ESCROW'",
                BigDecimal.class);
        assertThat(escrowNetto).isEqualByComparingTo(BigDecimal.ZERO); // ADR-0004 тест 5

        // истории: hold COMMITTED (flip) и выплата
        List<JournalEntryEntity> orderEntries = entries.findAll().stream()
                .filter(e -> e.getOrder() != null && e.getOrder().getId().equals(order.getId()))
                .toList();
        assertThat(orderEntries).hasSize(2); // hold + commit
    }

    @Test
    void cancelVoidsHoldAndRefundsCustomer() {
        UserEntity customer = users.save(new UserEntity(1010L, "void_customer"));
        UserEntity executor = users.save(new UserEntity(1011L, "void_executor"));
        wallet.topUp(customer, new BigDecimal("500.0000"), "пополнение");

        OrderEntity order = orders.save(new OrderEntity(
                "Лаба", "Описание лабы", new BigDecimal("400.0000"), customer));
        lifecycle.publish(order, customer);
        lifecycle.cancel(order.getId(), customer, "передумал");

        // ADR-0004 тест 6: available восстановлен полностью; статус — из БД
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo(new BigDecimal("500.0000"));
        String status = jdbc.queryForObject(
                "SELECT status FROM orders WHERE id = ?", String.class, order.getId());
        assertThat(status).isEqualTo(OrderStatus.CANCELLED.name());
    }

    @Test
    void publishWithoutFundsIsAtomic() {
        UserEntity customer = users.save(new UserEntity(1020L, "poor_customer"));
        OrderEntity order = orders.save(new OrderEntity(
                "Лаба", "Описание лабы", new BigDecimal("500.0000"), customer));

        // ADR-0004 тест 7: заказ остался DRAFT, холда нет — статус из БД
        assertThatThrownBy(() -> lifecycle.publish(order, customer))
                .isInstanceOf(InsufficientFundsException.class);
        String status = jdbc.queryForObject(
                "SELECT status FROM orders WHERE id = ?", String.class, order.getId());
        assertThat(status).isEqualTo(OrderStatus.DRAFT.name());
        assertThat(entries.findByIdempotencyKey("hold:order:" + order.getId())).isEmpty();
    }

    @Test
    void doubleApproveAndDoubleVoidAreIdempotent() {
        UserEntity customer = users.save(new UserEntity(1030L, "idem_customer"));
        UserEntity executor = users.save(new UserEntity(1031L, "idem_executor"));
        wallet.topUp(customer, new BigDecimal("1000.0000"), "пополнение");
        OrderEntity order = orders.save(new OrderEntity(
                "Лаба", "Описание лабы", new BigDecimal("250.0000"), customer));
        lifecycle.publish(order, customer);
        lifecycle.capture(order.getId(), executor);
        lifecycle.startWork(order.getId(), executor);
        lifecycle.deliver(order.getId(), executor);
        lifecycle.approve(order.getId(), customer);

        assertThat(lifecycle.approve(order.getId(), customer).getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM order_status_history WHERE order_id = ? AND to_status = 'COMPLETED'
                """, Long.class, order.getId())).isEqualTo(1L);
        assertThat(wallet.availableOf(executor)).isEqualByComparingTo(new BigDecimal("250.0000"));

        // прямой повторный void уже завершённой брони — no-op (ADR-0004 п.3)
        wallet.voidOrder(order.getId());
        wallet.voidOrder(order.getId());
        assertThat(wallet.availableOf(executor)).isEqualByComparingTo(new BigDecimal("250.0000"));
    }

    @Test
    void concurrentHoldsOnlyOneWinsWhenFundsForOne() throws Exception {
        // ADR-0004 тест 3: два publish при available только на один — ровно один проходит
        UserEntity customer = users.save(new UserEntity(1040L, "race_customer"));
        wallet.topUp(customer, new BigDecimal("300.0000"), "пополнение на один холд");

        OrderEntity orderA = orders.save(new OrderEntity(
                "Лаба A", "Описание", new BigDecimal("300.0000"), customer));
        OrderEntity orderB = orders.save(new OrderEntity(
                "Лаба B", "Описание", new BigDecimal("300.0000"), customer));

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = pool.submit(holdRace(barrier, orderA, customer));
            Future<Boolean> second = pool.submit(holdRace(barrier, orderB, customer));

            int wins = (first.get(15, TimeUnit.SECONDS) ? 1 : 0) + (second.get(15, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(wins).as("ровно один холд должен пройти").isEqualTo(1);

            // Статусы читаем из БД: у побеждённого publish откатился в DRAFT,
            // но entity в памяти потока могла остаться изменённой — источника правды нет
            String statusA = jdbc.queryForObject(
                    "SELECT status FROM orders WHERE id = ?", String.class, orderA.getId());
            String statusB = jdbc.queryForObject(
                    "SELECT status FROM orders WHERE id = ?", String.class, orderB.getId());
            assertThat(statusA + "|" + statusB).matches("PUBLISHED\\|DRAFT|DRAFT\\|PUBLISHED");
            assertThat(wallet.availableOf(customer)).isEqualByComparingTo(BigDecimal.ZERO);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentFirstTopUpWithSameKeyCreatesOneAccountAndEntry() throws Exception {
        UserEntity user = users.save(new UserEntity(1070L, "retry_topup"));
        var requestId = java.util.UUID.randomUUID();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Long> topUp = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return wallet.topUp(user, new BigDecimal("100"), "virtual", requestId).getId();
            };
            var first = pool.submit(topUp);
            var second = pool.submit(topUp);
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
        }
        assertThat(wallet.availableOf(user)).isEqualByComparingTo("100");
        assertThatThrownBy(() -> wallet.topUp(user, new BigDecimal("101"), "virtual", requestId))
                .isInstanceOf(IllegalStateException.class);
    }

    private java.util.concurrent.Callable<Boolean> holdRace(CyclicBarrier barrier,
                                                            OrderEntity order, UserEntity customer) {
        return () -> {
            barrier.await(5, TimeUnit.SECONDS);
            try {
                lifecycle.publish(order, customer);
                return true;
            } catch (InsufficientFundsException e) {
                return false;
            }
        };
    }

    @Test
    void unbalancedEntryRejectedByDeferredTrigger() {
        // ADR-0004 Последствия: несбалансированный insert отклоняется на commit транзакции
        UserEntity customer = users.save(new UserEntity(1050L, "trigger_customer"));
        wallet.topUp(customer, new BigDecimal("100.0000"), "пополнение");

        Long userAccountId = jdbc.queryForObject(
                "SELECT id FROM accounts WHERE owner_user_id = ?", Long.class, customer.getId());

        // Единственная проводка без пары (сумма = -100 ≠ 0) в одной транзакции:
        // deferred-триггер проверяет баланс на COMMIT и откатывает всю транзакцию.
        // Сообщение триггера сидит в cause-цепочке (Transaction → PSQLException) — ищем корень.
        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
                    Long entryId = jdbc.queryForObject(
                            "INSERT INTO journal_entries (idempotency_key, status, description) "
                                    + "VALUES ('test-unbalanced-" + System.nanoTime() + "', 'PENDING', 'сломанная проводка') RETURNING id",
                            Long.class);
                    jdbc.update("INSERT INTO postings (entry_id, account_id, amount) VALUES (?, ?, -100)",
                            entryId, userAccountId);
                }))
                .hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class)
                .satisfies(e -> assertThat(streamCauses(e).anyMatch(
                        c -> c.getMessage() != null && c.getMessage().contains("не сходится"))).isTrue());
    }

    @Autowired
    private org.springframework.transaction.support.TransactionTemplate txTemplate;

    @Test
    void holdIdempotencySameKeyReturnsSameEntry() {
        // ADR-0004 тест 2: повторный hold того же заказа возвращает ту же entry
        UserEntity customer = users.save(new UserEntity(1060L, "idem_hold_customer"));
        wallet.topUp(customer, new BigDecimal("500.0000"), "пополнение");
        OrderEntity order = orders.save(new OrderEntity(
                "Лаба", "Описание", new BigDecimal("200.0000"), customer));

        lifecycle.publish(order, customer);
        JournalEntryEntity holdAgain = wallet.holdForOrder(order, customer, order.getPrice());

        assertThat(holdAgain.getIdempotencyKey()).isEqualTo("hold:order:" + order.getId());
        long holdCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM journal_entries WHERE idempotency_key = ?",
                Long.class, "hold:order:" + order.getId());
        assertThat(holdCount).isEqualTo(1); // дублей нет
        // деньги списаны один раз
        assertThat(wallet.availableOf(customer)).isEqualByComparingTo(new BigDecimal("300.0000"));
    }

    private static java.util.stream.Stream<Throwable> streamCauses(Throwable e) {
        java.util.stream.Stream.Builder<Throwable> builder = java.util.stream.Stream.builder();
        Throwable current = e;
        while (current != null) {
            builder.add(current);
            current = current.getCause() == current ? null : current.getCause();
        }
        return builder.build();
    }
}
