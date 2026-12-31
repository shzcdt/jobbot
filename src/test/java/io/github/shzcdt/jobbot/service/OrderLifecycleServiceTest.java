package io.github.shzcdt.jobbot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.OrderStatusHistoryEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.OrderStatusHistoryRepository;
import io.github.shzcdt.jobbot.wallet.WalletService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderLifecycleServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private OrderRepository orders;

    @Mock
    private OrderStatusHistoryRepository history;

    @Mock
    private WalletService wallet;

    @Mock
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    private OrderLifecycleService service;
    private UserEntity customer;
    private UserEntity executor;

    @BeforeEach
    void setUp() {
        service = new OrderLifecycleService(orders, history, FIXED_CLOCK, wallet, eventPublisher);
        customer = new UserEntity(100L, "customer");
        executor = new UserEntity(200L, "executor");
    }

    private OrderEntity draft() {
        OrderEntity order = new OrderEntity("Лаба по физике", "Оформить отчёт по механике",
                new BigDecimal("500"), customer);
        org.springframework.test.util.ReflectionTestUtils.setField(order, "id", 5L);
        return order;
    }

    @Test
    void publishSetsDeadlineAndWritesHistory() {
        OrderEntity order = draft();
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(order));
        when(orders.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        OrderEntity published = service.publish(order, customer);

        assertThat(published.getStatus()).isEqualTo(OrderStatus.PUBLISHED);
        assertThat(published.getAcceptDeadline()).isEqualTo(NOW.plus(OrderLifecycleService.ACCEPT_WINDOW));
        // эскроу-холд вызван в той же транзакции публикации (ADR-0004 п.8)
        verify(wallet).holdForOrder(order, customer, order.getPrice());
        verify(orders).save(order);
        verify(history).save(argThat(h ->
                h != null
                        && h.getFromStatus() == OrderStatus.DRAFT
                        && h.getToStatus() == OrderStatus.PUBLISHED));
    }

    @Test
    void publishWithoutFundsRollsBackTransition() {
        OrderEntity order = draft();
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(order));
        org.mockito.Mockito.doThrow(new io.github.shzcdt.jobbot.wallet.InsufficientFundsException("мало денег"))
                .when(wallet).holdForOrder(order, customer, order.getPrice());

        assertThatThrownBy(() -> service.publish(order, customer))
                .isInstanceOf(io.github.shzcdt.jobbot.wallet.InsufficientFundsException.class);
        // статус заказа не изменился — переход откатился целиком
        assertThat(order.getStatus()).isEqualTo(OrderStatus.DRAFT);
    }

    @Test
    void captureSuccessRecordsHistory() {
        OrderEntity published = draft();
        published.setStatus(OrderStatus.PUBLISHED);
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(published));

        OrderEntity captured = service.capture(5L, executor);

        assertThat(captured).isSameAs(published);
        assertThat(captured.getStatus()).isEqualTo(OrderStatus.ASSIGNED);
        assertThat(captured.getExecutor()).isSameAs(executor);
        verify(history).save(argThat(h ->
                h != null && h.getToStatus() == OrderStatus.ASSIGNED && h.getActor() == executor));
    }

    @Test
    void captureLostRaceThrowsUserFriendlyError() {
        OrderEntity assigned = draft();
        assigned.setStatus(OrderStatus.ASSIGNED);
        assigned.setExecutor(new UserEntity(300L, "winner"));
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(assigned));

        assertThatThrownBy(() -> service.capture(5L, executor))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("успел раньше");
        verify(history, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void deliverSetsAutoApproveWindow() {
        OrderEntity order = draft();
        order.setStatus(OrderStatus.IN_WORK);
        order.setExecutor(executor);
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(order));
        when(orders.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        OrderEntity delivered = service.deliver(5L, executor);

        assertThat(delivered.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(delivered.getAutoApproveAt()).isEqualTo(NOW.plus(OrderLifecycleService.AUTO_APPROVE_WINDOW));
    }

    @Test
    void approvePaysExecutorViaEscrowCommit() {
        OrderEntity order = draft();
        order.setStatus(OrderStatus.DELIVERED);
        order.setExecutor(executor);
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(order));
        when(orders.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.approve(5L, customer);

        verify(wallet).commitOrder(order, executor, order.getPrice());
        // событие завершения сделки опубликовано (уведомления слушают после коммита)
        verify(eventPublisher).publishEvent(argThat((Object e) ->
                e instanceof io.github.shzcdt.jobbot.domain.events.OrderCompletedEvent completed
                        && completed.customerTelegramId() == 100L
                        && completed.executorTelegramId() == 200L));
    }

    @Test
    void approveByNonCustomerIsRejected() {
        OrderEntity order = draft();
        order.setStatus(OrderStatus.DELIVERED);
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.approve(5L, executor))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("участнику");
    }

    @Test
    void invalidTransitionIsRejected() {
        OrderEntity completed = draft();
        completed.setStatus(OrderStatus.COMPLETED);
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(completed));

        assertThatThrownBy(() -> service.cancel(5L, customer, "передумал"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Недопустимый переход");
    }
    @Test
    void strangersCannotPublishCancelOrCaptureOwnOrder() {
        OrderEntity order = draft();
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.publish(order, executor)).isInstanceOf(OrderAccessException.class);
        assertThatThrownBy(() -> service.cancel(5L, executor, null)).isInstanceOf(OrderAccessException.class);
        assertThatThrownBy(() -> service.capture(5L, customer)).isInstanceOf(OrderAccessException.class);
        verifyNoInteractions(wallet, eventPublisher, history);
    }

    @Test
    void captureAtDeadlineIsRejectedAndDuplicateCaptureHasNoEffects() {
        OrderEntity order = draft();
        order.setStatus(OrderStatus.PUBLISHED);
        order.setAcceptDeadline(NOW);
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.capture(5L, executor)).hasMessageContaining("истёк");
        order.setStatus(OrderStatus.ASSIGNED);
        order.setExecutor(executor);
        assertThat(service.capture(5L, executor)).isSameAs(order);
        verifyNoInteractions(wallet, eventPublisher, history);
    }
}
