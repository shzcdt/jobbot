package io.github.shzcdt.jobbot.repository;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    List<OrderEntity> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    /** Лента для исполнителя: валидируется в сервисе (фаза 3) — здесь базовая выборка по статусу. */
    List<OrderEntity> findByStatusOrderByCreatedAtDesc(OrderStatus status);

    List<OrderEntity> findByExecutorIdOrderByCreatedAtDesc(Long executorId);
}
