package io.github.shzcdt.jobbot.bot.state;

import java.math.BigDecimal;

/** Черновик заказа, собираемый FSM-диалогом до сохранения в БД. */
public record OrderDraft(String title, String description, BigDecimal price) {

    public OrderDraft withTitle(String title) {
        return new OrderDraft(title, description, price);
    }

    public OrderDraft withDescription(String description) {
        return new OrderDraft(title, description, price);
    }

    public OrderDraft withPrice(BigDecimal price) {
        return new OrderDraft(title, description, price);
    }
}
