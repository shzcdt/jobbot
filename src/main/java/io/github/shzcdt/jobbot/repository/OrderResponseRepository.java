package io.github.shzcdt.jobbot.repository;

import io.github.shzcdt.jobbot.domain.OrderResponseEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderResponseRepository extends JpaRepository<OrderResponseEntity, Long> {

    boolean existsByOrderIdAndExecutorId(Long orderId, Long executorId);

    List<OrderResponseEntity> findByOrderIdOrderByCreatedAtDesc(Long orderId);

    List<OrderResponseEntity> findByExecutorIdOrderByCreatedAtDesc(Long executorId);
}
