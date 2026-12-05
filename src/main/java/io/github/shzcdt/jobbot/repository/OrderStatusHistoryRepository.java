package io.github.shzcdt.jobbot.repository;

import io.github.shzcdt.jobbot.domain.OrderStatusHistoryEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistoryEntity, Long> {

    List<OrderStatusHistoryEntity> findByOrderId(Long orderId);
}
