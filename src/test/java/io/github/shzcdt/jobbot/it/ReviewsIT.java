package io.github.shzcdt.jobbot.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.ReviewEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import io.github.shzcdt.jobbot.repository.ReviewRepository;
import io.github.shzcdt.jobbot.repository.UserRepository;
import io.github.shzcdt.jobbot.service.ReviewService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Отзывы в реальной БД: UNIQUE(order_id, author_id) ловит дубли на уровне БД,
 * AVG-рейтинг считается по цели (ADR-0005 п.7–8, тесты п.10).
 */
@Testcontainers
@SpringBootTest
class ReviewsIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private UserRepository users;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private ReviewRepository reviews;

    @Autowired
    private ReviewService reviewService;

    @Test
    void duplicateReviewRejectedByDbConstraintAndAvgIsCorrect() {
        UserEntity customer = users.save(new UserEntity(1100L, "rev_customer"));
        UserEntity executor = users.save(new UserEntity(1101L, "rev_executor"));
        OrderEntity order = orders.save(new OrderEntity(
                "Лаба", "Описание лабы", new BigDecimal("500.0000"), customer));
        order.setStatus(OrderStatus.COMPLETED);
        order.setExecutor(executor);
        orders.save(order);

        reviewService.submit(order.getId(), customer, 5, null);
        reviewService.submit(order.getId(), executor, 3, null);

        // дубль от заказчика — констрейнт БД
        assertThatThrownBy(() -> reviews.save(new ReviewEntity(order, customer, executor, 4, null)))
                .isInstanceOf(DataIntegrityViolationException.class);

        var summary = reviewService.ratingOf(executor);
        assertThat(summary.average()).isEqualTo(5.0);
        assertThat(summary.count()).isEqualTo(1);
        var summaryCustomer = reviewService.ratingOf(customer);
        assertThat(summaryCustomer.average()).isEqualTo(3.0);
    }
}
