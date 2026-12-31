package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.time.Clock;
import java.time.Instant;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Таймаут-джоба (ADR-0005 решение про таймауты; образец — Avito Order-Expiration):
 * - заказ не взят за 24ч (accept_deadline) → EXPIRED, эскроу возвращён заказчику;
 * - работа не принята за 14 дней (auto_approve_at) → авто-принятие, выплата исполнителю.
 *
 * @SchedulerLock: в нескольких инстансах джоба защищена от штатного параллельного запуска
 * (блокировка в таблице shedlock, миграция V6).
 */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = "jobbot.orders.timeout-enabled", havingValue = "true", matchIfMissing = true)
public class OrderTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutJob.class);
    private static final PageRequest BATCH = PageRequest.of(0, 100);

    private final OrderRepository orders;
    private final OrderLifecycleService lifecycle;
    private final Clock clock;

    public OrderTimeoutJob(OrderRepository orders, OrderLifecycleService lifecycle, Clock clock) {
        this.orders = orders;
        this.lifecycle = lifecycle;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    @SchedulerLock(name = "order-timeout-job", lockAtMostFor = "PT55S")
    public void processTimeouts() {
        Instant now = Instant.now(clock);
        orders.findExpired(now, BATCH).forEach(id -> process(id, lifecycle::expire));
        orders.findAutoApprovable(now, BATCH).forEach(id -> process(id, lifecycle::autoApprove));
    }

    private void process(Long id, Consumer<Long> transition) {
        try {
            transition.accept(id);
        } catch (RuntimeException e) {
            log.error("Failed to process order timeout for {}", id, e);
        }
    }
}
