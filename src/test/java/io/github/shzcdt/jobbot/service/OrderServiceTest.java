package io.github.shzcdt.jobbot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orders;

    private final UserEntity customer = new UserEntity(1L, "ivan");

    @Test
    void rejectsZeroNullAndNegativePrice() {
        OrderService service = new OrderService(orders, null);

        assertThatThrownBy(() -> service.createDraft(customer, "t", "d", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.createDraft(customer, "t", "d", BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.createDraft(customer, "t", "d", new BigDecimal("-5")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(orders);
    }

    @Test
    void savesDraftWithDRAFTStatusAndCustomer() {
        OrderService service = new OrderService(orders, null);
        when(orders.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        OrderEntity saved = service.createDraft(customer, "Лаба", "Описание лабы", new BigDecimal("500"));

        assertThat(saved.getStatus()).isEqualTo(OrderStatus.DRAFT);
        assertThat(saved.getCustomer()).isSameAs(customer);
        assertThat(saved.getPrice()).isEqualByComparingTo(new BigDecimal("500"));
    }
}
