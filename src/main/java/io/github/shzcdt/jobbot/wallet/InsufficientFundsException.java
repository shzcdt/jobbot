package io.github.shzcdt.jobbot.wallet;

/** Недостаточно средств для холда: публикация заказа атомарно откатывается (ADR-0004 п.8). */
public class InsufficientFundsException extends RuntimeException {

    public InsufficientFundsException(String message) {
        super(message);
    }
}
