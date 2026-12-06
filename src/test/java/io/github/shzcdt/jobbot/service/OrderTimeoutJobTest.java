package io.github.shzcdt.jobbot.service;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderTimeoutJobTest {

    private static final Instant NOW = Instant.parse("2026-12-07T00:00:00Z");

    @Mock
    private OrderRepository orders;

    @Mock
    private OrderLifecycleService lifecycle;

    private OrderTimeoutJob job;

    @BeforeEach
    void setUp() {
        job = new OrderTimeoutJob(orders, lifecycle, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void expiresOrdersPastAcceptDeadline() {
        OrderEntity stale = new OrderEntity("Лаба", "Описание", new java.math.BigDecimal("500"), null);
        when(orders.findExpired(NOW)).thenReturn(List.of(stale));

        job.processTimeouts();

        verify(lifecycle).expire(stale.getId());
        verify(lifecycle, never()).autoApprove(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void autoApprovesDeliveredWorkPastWindow() {
        OrderEntity overdue = new OrderEntity("Лаба", "Описание", new java.math.BigDecimal("500"), null);
        when(orders.findAutoApprovable(NOW)).thenReturn(List.of(overdue));

        job.processTimeouts();

        verify(lifecycle).autoApprove(overdue.getId());
        verify(lifecycle, never()).expire(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void nothingToDoWhenNoTimeouts() {
        when(orders.findExpired(NOW)).thenReturn(List.of());
        when(orders.findAutoApprovable(NOW)).thenReturn(List.of());

        job.processTimeouts();

        verify(lifecycle, never()).expire(org.mockito.ArgumentMatchers.anyLong());
        verify(lifecycle, never()).autoApprove(org.mockito.ArgumentMatchers.anyLong());
    }
}
