package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.time.Clock;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrderQueryService {

    private final OrderRepository orders;
    private final Clock clock;

    public OrderQueryService(OrderRepository orders, Clock clock) {
        this.orders = orders;
        this.clock = clock;
    }

    public OrderEntity visibleOrder(Long orderId, Long userId) {
        return orders.findVisible(orderId, userId, clock.instant()).orElseThrow(OrderNotFoundException::new);
    }

    public Slice<OrderEntity> availableForExecutor(Long executorId, Pageable page) {
        return orders.findAvailableForExecutor(executorId, clock.instant(), page);
    }

    public Slice<OrderEntity> ordersOfCustomer(Long customerId, Pageable page) {
        return orders.findByCustomerIdOrderByCreatedAtDescIdDesc(customerId, page);
    }

    public Slice<OrderEntity> jobsOfExecutor(Long executorId, Pageable page) {
        return orders.findByExecutorIdOrderByCreatedAtDescIdDesc(executorId, page);
    }
}
