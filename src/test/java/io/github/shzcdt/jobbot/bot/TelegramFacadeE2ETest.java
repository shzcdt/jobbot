package io.github.shzcdt.jobbot.bot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.shzcdt.jobbot.bot.handler.AskDescriptionHandler;
import io.github.shzcdt.jobbot.bot.handler.AskPriceHandler;
import io.github.shzcdt.jobbot.bot.handler.AskTitleHandler;
import io.github.shzcdt.jobbot.bot.handler.MainMenuHandler;
import io.github.shzcdt.jobbot.bot.handler.callback.MenuCallbackHandler;
import io.github.shzcdt.jobbot.bot.handler.callback.OrderDialogCallbackHandler;
import io.github.shzcdt.jobbot.bot.handler.callback.RoleCallbackHandler;
import io.github.shzcdt.jobbot.bot.state.DialogState;
import io.github.shzcdt.jobbot.bot.state.DialogStateCache;
import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.service.OrderLifecycleService;
import io.github.shzcdt.jobbot.service.OrderQueryService;
import io.github.shzcdt.jobbot.service.OrderService;
import io.github.shzcdt.jobbot.service.UserService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.telegram.telegrambots.meta.api.objects.Update;

/**
 * End-to-end smoke бот-слоя: фейковые Update → фасад → FSM/колбэки → сервисы (моки) → мок-сендер.
 */
@ExtendWith(MockitoExtension.class)
class TelegramFacadeE2ETest {

    @Mock
    private UserService userService;

    @Mock
    private OrderService orderService;

    @Mock
    private OrderLifecycleService lifecycleService;

    @Mock
    private OrderQueryService orderQueryService;

    @Mock
    private io.github.shzcdt.jobbot.wallet.WalletService walletService;

    @Mock
    private io.github.shzcdt.jobbot.service.ReviewService reviewService;

    @Mock
    private TelegramPort port;

    private TelegramFacade facade;
    private DialogStateCache cache;

    @BeforeEach
    void setUp() {
        cache = new DialogStateCache();
        facade = new TelegramFacade(
                new TelegramUpdateMapper(),
                List.of(
                        new MainMenuHandler(userService),
                        new AskTitleHandler(cache),
                        new AskDescriptionHandler(cache),
                        new AskPriceHandler(cache)),
                List.of(
                        new RoleCallbackHandler(userService),
                        new OrderDialogCallbackHandler(cache, userService, orderService, lifecycleService),
                        new MenuCallbackHandler(orderQueryService, userService, walletService, reviewService),
                        new io.github.shzcdt.jobbot.bot.handler.callback.ReviewCallbackHandler(userService, reviewService)),
                cache,
                port,
                new ChatRateLimiter());
    }

    @Test
    void fullOrderDialogEndToEnd() {
        when(userService.getOrCreate(1L, "ivan")).thenReturn(new UserEntity(1L, "ivan"));
        when(orderService.createDraft(any(UserEntity.class), eq("Лаба по физике"),
                eq("Оформить отчёт по механике"), eq(new BigDecimal("500.5"))))
                .thenAnswer(invocation -> new OrderEntity(
                        invocation.getArgument(1), invocation.getArgument(2),
                        invocation.getArgument(3), invocation.getArgument(0)));
        when(lifecycleService.publish(any(OrderEntity.class), any(UserEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        facade.consume(List.of(TestUpdates.textUpdate(1, 1L, "/start")));
        facade.consume(List.of(TestUpdates.callbackUpdate(2, 1L, "order:new")));
        facade.consume(List.of(TestUpdates.textUpdate(3, 1L, "Лаба по физике")));
        facade.consume(List.of(TestUpdates.textUpdate(4, 1L, "Оформить отчёт по механике")));
        facade.consume(List.of(TestUpdates.textUpdate(5, 1L, "500,50")));

        verify(port).send(argThat(message ->
                message.text().contains("500.5") && !message.buttons().isEmpty()));

        facade.consume(List.of(TestUpdates.callbackUpdate(6, 1L, "order:confirm")));

        verify(orderService).createDraft(any(UserEntity.class), eq("Лаба по физике"),
                eq("Оформить отчёт по механике"), argThat(p -> p.compareTo(new BigDecimal("500.50")) == 0));
        verify(lifecycleService).publish(any(OrderEntity.class), any(UserEntity.class));
        verify(port).send(argThat(message -> message.text().contains("опубликовано")));
        assertThat(cache.stateOf(1L)).isEqualTo(DialogState.MAIN_MENU);
    }

    @Test
    void executorTakesOrder() {
        when(userService.getOrCreate(2L, "ivan")).thenReturn(new UserEntity(2L, "ivan"));

        facade.consume(List.of(TestUpdates.callbackUpdate(1, 2L, "order:take:77")));

        verify(lifecycleService).capture(eq(77L), any(UserEntity.class));
        verify(port).send(argThat(message -> message.text().contains("твой")));
    }

    @Test
    void lostRaceShowsFriendlyError() {
        when(userService.getOrCreate(2L, "ivan")).thenReturn(new UserEntity(2L, "ivan"));
        when(lifecycleService.capture(eq(77L), any(UserEntity.class)))
                .thenThrow(new IllegalStateException("Кто-то успел раньше тебя ⏳"));

        facade.consume(List.of(TestUpdates.callbackUpdate(1, 2L, "order:take:77")));

        verify(port).send(argThat(message -> message.text().contains("успел раньше")));
    }

    @Test
    void startResetsInterruptedDialog() {
        when(userService.getOrCreate(1L, "ivan")).thenReturn(new UserEntity(1L, "ivan"));

        facade.consume(List.of(TestUpdates.callbackUpdate(1, 1L, "order:new")));
        assertThat(cache.stateOf(1L)).isEqualTo(DialogState.ORDER_ASK_TITLE);

        facade.consume(List.of(TestUpdates.textUpdate(2, 1L, "/start")));
        assertThat(cache.stateOf(1L)).isEqualTo(DialogState.MAIN_MENU);
    }

    @Test
    void unknownCallbackPrefixGetsFallback() {
        facade.consume(List.of(TestUpdates.callbackUpdate(1, 1L, "wat:question")));
        verify(port).send(argThat(message -> message.text().contains("Неизвестное действие")));
    }
}
