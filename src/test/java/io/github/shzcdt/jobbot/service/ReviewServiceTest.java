package io.github.shzcdt.jobbot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.ReviewEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.ReviewRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    @Mock
    private OrderRepository orders;

    @Mock
    private ReviewRepository reviews;

    private ReviewService service;
    private UserEntity customer;
    private UserEntity executor;
    private OrderEntity completed;

    @BeforeEach
    void setUp() {
        service = new ReviewService(orders, reviews);
        customer = new UserEntity(100L, "customer");
        executor = new UserEntity(200L, "executor");
        completed = new OrderEntity("Лаба", "Описание", new BigDecimal("500"), customer);
        completed.setStatus(OrderStatus.COMPLETED);
        completed.setExecutor(executor);
    }

    @Test
    void customerRatesExecutor() {
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(completed));
        when(reviews.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ReviewEntity saved = service.submit(5L, customer, 5, null);

        assertThat(saved.getRating()).isEqualTo(5);
    }

    @Test
    void executorRatesCustomerToo() {
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(completed));
        when(reviews.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(service.submit(5L, executor, 4, null)).isNotNull();
    }

    @Test
    void rejectsNonCompletedOrder() {
        OrderEntity published = new OrderEntity("Лаба", "Описание", new BigDecimal("500"), customer);
        published.setStatus(OrderStatus.PUBLISHED);
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(published));

        assertThatThrownBy(() -> service.submit(5L, customer, 5, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("завершённый");
    }

    @Test
    void rejectsOutsiderAuthor() {
        UserEntity outsider = new UserEntity(999L, "outsider");
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(completed));

        assertThatThrownBy(() -> service.submit(5L, outsider, 5, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("участник");
    }

    @Test
    void rejectsRatingOutOfBounds() {
        assertThatThrownBy(() -> service.submit(5L, customer, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.submit(5L, customer, 6, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void duplicateReviewMapsToFriendlyException() {
        when(orders.findForUpdate(5L)).thenReturn(Optional.of(completed));
        when(reviews.save(any())).thenThrow(new DataIntegrityViolationException("uq_review_order_author"));

        assertThatThrownBy(() -> service.submit(5L, customer, 5, null))
                .isInstanceOf(ReviewService.AlreadyReviewedException.class)
                .hasMessageContaining("уже оставлен");
    }

    @Test
    void ratingSummaryAveragesByTarget() {
        when(reviews.averageRating(org.mockito.ArgumentMatchers.any())).thenReturn(4.5);
        when(reviews.countByTargetId(org.mockito.ArgumentMatchers.any())).thenReturn(2L);

        ReviewService.RatingSummary summary = service.ratingOf(executor);

        assertThat(summary.average()).isEqualTo(4.5);
        assertThat(summary.count()).isEqualTo(2);
    }
}
