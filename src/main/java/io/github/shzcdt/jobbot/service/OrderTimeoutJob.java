package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.time.Clock;
import java.time.Instant;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Таймаут-джоба (ADR-0005 решение про таймауты; образец — Avito Order-Expiration):
 * - заказ не взят за 24ч (accept_deadline) → EXPIRED, эскроу возвращён заказчику;
 * - работа не принята за 14 дней (auto_approve_at) → авто-принятие, выплата исполнителю.
 *
 * @SchedulerLock: в нескольких инстансах джоба выполняется ровно один раз
 * (блокировка в таблице shedlock, миграция V6).
 */
@Component
public class OrderTimeoutJob {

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
        orders.findExpired(now).forEach(order -> lifecycle.expire(order.getId()));
        orders.findAutoApprovable(now).forEach(order -> lifecycle.autoApprove(order.getId()));
    }
}
