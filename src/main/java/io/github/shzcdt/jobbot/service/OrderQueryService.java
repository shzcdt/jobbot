package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.time.Clock;
import java.util.List;
import org.springframework.data.domain.Pageable;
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

    public List<OrderEntity> availableForExecutor(Long executorId, Pageable page) {
        return orders.findAvailableForExecutor(executorId, clock.instant(), page);
    }

    public List<OrderEntity> ordersOfCustomer(Long customerId, Pageable page) {
        return orders.findByCustomerIdOrderByCreatedAtDescIdDesc(customerId, page);
    }

    public List<OrderEntity> jobsOfExecutor(Long executorId, Pageable page) {
        return orders.findByExecutorIdOrderByCreatedAtDescIdDesc(executorId, page);
    }
}
