package io.github.shzcdt.jobbot.service;

public class OrderNotFoundException extends java.util.NoSuchElementException {

    public OrderNotFoundException() {
        super("Заказ не найден");
    }
}
