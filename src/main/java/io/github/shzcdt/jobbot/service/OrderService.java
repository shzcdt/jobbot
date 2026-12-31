package io.github.shzcdt.jobbot.service;

import io.github.shzcdt.jobbot.domain.BusinessConflictException;
import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.repository.OrderRepository;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orders;
    private final OrderLifecycleService lifecycle;

    public OrderService(OrderRepository orders, OrderLifecycleService lifecycle) {
        this.orders = orders;
        this.lifecycle = lifecycle;
    }

    @Transactional
    public OrderEntity createDraft(UserEntity customer, String title, String description, BigDecimal price) {
        validate(customer, title, description, price);
        return orders.save(new OrderEntity(title, description, price, customer));
    }

    @Transactional
    public OrderEntity createDraft(UserEntity customer, String title, String description,
                                   BigDecimal price, UUID requestId) {
        validate(customer, title, description, price);
        orders.insertDraft(customer.getId(), Objects.requireNonNull(requestId), title, description, price);
        OrderEntity order = orders.findByCustomerIdAndRequestId(customer.getId(), requestId).orElseThrow();
        if (!order.getTitle().equals(title) || !order.getDescription().equals(description)
                || order.getPrice().compareTo(price) != 0) {
            throw new BusinessConflictException("Ключ создания заказа уже использован для другого запроса");
        }
        return order;
    }

    @Transactional
    public OrderEntity createAndPublish(UserEntity customer, String title, String description,
                                        BigDecimal price, UUID requestId) {
        OrderEntity order = createDraft(customer, title, description, price, requestId);
        if (order.getStatus() == OrderStatus.DRAFT) {
            return lifecycle.publish(order, customer);
        }
        return order;
    }

    @Transactional(readOnly = true)
    public Optional<OrderEntity> findCreatedBy(UserEntity customer, UUID requestId) {
        if (customer.isBlocked()) {
            throw new OrderAccessException("Пользователь заблокирован");
        }
        return orders.findByCustomerIdAndRequestId(customer.getId(), requestId);
    }

    private void validate(UserEntity customer, String title, String description, BigDecimal price) {
        if (customer == null || customer.isBlocked()) {
            throw new OrderAccessException("Для создания заказа требуется доступ");
        }
        if (title == null || title.isBlank() || title.length() > 255
                || description == null || description.isBlank() || description.length() > 4_000) {
            throw new IllegalArgumentException("Некорректное название или описание заказа");
        }
        if (price == null || price.signum() <= 0 || price.stripTrailingZeros().scale() > 4
                || price.precision() - (long) price.scale() > 15) {
            throw new IllegalArgumentException("Цена должна быть положительной и помещаться в NUMERIC(19,4)");
        }
    }
}
