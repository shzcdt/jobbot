package io.github.shzcdt.jobbot.service;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class OrderTimeoutJobTest {

    private static final Instant NOW = Instant.parse("2026-12-07T00:00:00Z");

    private static final PageRequest BATCH = PageRequest.of(0, 100);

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
        when(orders.findExpired(NOW, BATCH)).thenReturn(List.of(42L));

        job.processTimeouts();

        verify(lifecycle).expire(42L);
        verify(lifecycle, never()).autoApprove(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void autoApprovesDeliveredWorkPastWindow() {
        when(orders.findAutoApprovable(NOW, BATCH)).thenReturn(List.of(42L));

        job.processTimeouts();

        verify(lifecycle).autoApprove(42L);
        verify(lifecycle, never()).expire(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void nothingToDoWhenNoTimeouts() {
        when(orders.findExpired(NOW, BATCH)).thenReturn(List.of());
        when(orders.findAutoApprovable(NOW, BATCH)).thenReturn(List.of());

        job.processTimeouts();

        verify(lifecycle, never()).expire(org.mockito.ArgumentMatchers.anyLong());
        verify(lifecycle, never()).autoApprove(org.mockito.ArgumentMatchers.anyLong());
    }
}
