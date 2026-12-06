package io.github.shzcdt.jobbot.bot;

import io.github.shzcdt.jobbot.domain.events.OrderCancelledEvent;
import io.github.shzcdt.jobbot.domain.events.OrderCompletedEvent;
import io.github.shzcdt.jobbot.domain.events.OrderDeliveredEvent;
import io.github.shzcdt.jobbot.domain.events.OrderPublishedEvent;
import io.github.shzcdt.jobbot.domain.events.OrderTakenEvent;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Уведомления участникам сделки (ADR-0005, матрица уведомлений).
 * AFTER_COMMIT: событие доходит только если транзакция перехода закоммитилась.
 * Пакет bot/ — единственный, кто знает, как доставить сообщение пользователю.
 */
@Component
public class NotificationListener {

    private final TelegramPort port;

    public NotificationListener(TelegramPort port) {
        this.port = port;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPublished(OrderPublishedEvent event) {
        port.send(OutgoingMessage.of(event.customerTelegramId(),
                "✅ Заказ #%d опубликован! Исполнители увидят его в ленте «Найти заказ».".formatted(event.orderId())));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTaken(OrderTakenEvent event) {
        port.send(OutgoingMessage.of(event.customerTelegramId(),
                "🛠 Исполнитель взял твой заказ #%d и приступает к работе.".formatted(event.orderId())));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDelivered(OrderDeliveredEvent event) {
        port.send(OutgoingMessage.of(event.customerTelegramId(),
                "📦 Работа по заказу #%d сдана! Проверь и прими — иначе авто-принятие через 14 дней.".formatted(event.orderId())));
        port.send(OutgoingMessage.of(event.executorTelegramId(),
                "📦 Работу сдал. Ждём подтверждения заказчика."));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCompleted(OrderCompletedEvent event) {
        port.send(OutgoingMessage.withButtons(event.customerTelegramId(),
                "✅ Заказ #%d завершён! Деньги переведены исполнителю.\nОцени работу исполнителя:".formatted(event.orderId()),
                reviewButtons(event.orderId())));
        port.send(OutgoingMessage.withButtons(event.executorTelegramId(),
                "✅ Заказ #%d принят — выплата зачислена на твой баланс.\nОцени заказчика:".formatted(event.orderId()),
                reviewButtons(event.orderId())));
    }

    /** Кнопки оценки 1–5 звёзд (ADR-0005 п.9): callback review:{orderId}:{rating}. */
    private List<List<InlineButton>> reviewButtons(Long orderId) {
        return List.of(
                List.of(new InlineButton("⭐", "review:%d:1".formatted(orderId)),
                        new InlineButton("⭐⭐", "review:%d:2".formatted(orderId)),
                        new InlineButton("⭐⭐⭐", "review:%d:3".formatted(orderId))),
                List.of(new InlineButton("⭐⭐⭐⭐", "review:%d:4".formatted(orderId)),
                        new InlineButton("⭐⭐⭐⭐⭐", "review:%d:5".formatted(orderId))));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCancelled(OrderCancelledEvent event) {
        port.send(OutgoingMessage.of(event.customerTelegramId(),
                "❌ Заказ #%d отменён. Эскроу-бронь возвращена на баланс.".formatted(event.orderId())));
        if (event.executorTelegramId() != null) {
            port.send(OutgoingMessage.of(event.executorTelegramId(),
                    "❌ Заказ #%d отменён заказчиком.".formatted(event.orderId())));
        }
    }
}
