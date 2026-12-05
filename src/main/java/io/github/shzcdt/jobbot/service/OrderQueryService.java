package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Запросы-витрины заказов для бот-меню (без Telegram-типов).
 */
@Service
public class OrderQueryService {

    private final OrderRepository orders;

    public OrderQueryService(OrderRepository orders) {
        this.orders = orders;
    }

    @Transactional(readOnly = true)
    public List<OrderEntity> availableForExecutor(Long executorTelegramId) {
        return orders.findAvailableForExecutor(executorTelegramId);
    }

    @Transactional(readOnly = true)
    public List<OrderEntity> ordersOfCustomer(Long customerId) {
        return orders.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    @Transactional(readOnly = true)
    public List<OrderEntity> jobsOfExecutor(Long executorId) {
        return orders.findByExecutorIdOrderByCreatedAtDesc(executorId);
    }
}
