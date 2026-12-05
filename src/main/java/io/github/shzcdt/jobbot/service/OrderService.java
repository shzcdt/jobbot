package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Заказы. Фаза 2: только создание черновика.
 * Фаза 3 добавит переходы статусов (publish/capture/...) и их enforcement.
 */
@Service
public class OrderService {

    private final OrderRepository orders;

    public OrderService(OrderRepository orders) {
        this.orders = orders;
    }

    @Transactional
    public OrderEntity createDraft(UserEntity customer, String title, String description, BigDecimal price) {
        if (price == null || price.signum() <= 0) {
            throw new IllegalArgumentException("Цена должна быть положительной");
        }
        return orders.save(new OrderEntity(title, description, price, customer));
    }
}
