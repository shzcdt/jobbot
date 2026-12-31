package io.github.shzcdt.jobbot.notification;

import io.github.shzcdt.jobbot.bot.InlineButton;
import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.eventing.OrderEventMessage;
import java.util.ArrayList;
import java.util.List;

final class NotificationMessages {

    private NotificationMessages() {
    }

    static List<OutgoingMessage> render(OrderEventMessage event) {
        long id = event.orderId();
        Long customer = event.customerTelegramId();
        Long executor = event.executorTelegramId();
        return switch (event.type()) {
            case PUBLISHED -> List.of(OutgoingMessage.of(customer,
                    "✅ Заказ #%d опубликован! Исполнители увидят его в ленте «Найти заказ».".formatted(id)));
            case TAKEN -> List.of(OutgoingMessage.of(customer,
                    "🛠 Исполнитель взял твой заказ #%d и приступает к работе.".formatted(id)));
            case DELIVERED -> List.of(
                    OutgoingMessage.of(customer,
                            "📦 Работа по заказу #%d сдана! Проверь и прими, иначе через 14 дней она будет принята автоматически."
                                    .formatted(id)),
                    OutgoingMessage.of(executor, "📦 Работу сдал. Ждём подтверждения заказчика."));
            case COMPLETED -> List.of(
                    OutgoingMessage.withButtons(customer,
                            "✅ Заказ #%d завершён! Деньги переведены исполнителю.\nОцени работу исполнителя:"
                                    .formatted(id), reviewButtons(id)),
                    OutgoingMessage.withButtons(executor,
                            "✅ Заказ #%d принят, выплата зачислена на баланс.\nОцени заказчика:"
                                    .formatted(id), reviewButtons(id)));
            case CANCELLED -> {
                var messages = new ArrayList<OutgoingMessage>();
                messages.add(OutgoingMessage.of(customer,
                        "❌ Заказ #%d отменён. Эскроу-бронь возвращена на баланс.".formatted(id)));
                if (executor != null) {
                    messages.add(OutgoingMessage.of(executor, "❌ Заказ #%d отменён.".formatted(id)));
                }
                yield List.copyOf(messages);
            }
            case EXPIRED -> List.of(OutgoingMessage.of(customer,
                    "⌛ Заказ #%d истёк. Эскроу-бронь возвращена на баланс.".formatted(id)));
        };
    }

    private static List<List<InlineButton>> reviewButtons(long orderId) {
        return List.of(
                List.of(review(orderId, 1), review(orderId, 2), review(orderId, 3)),
                List.of(review(orderId, 4), review(orderId, 5)));
    }

    private static InlineButton review(long orderId, int rating) {
        return new InlineButton("⭐".repeat(rating), "review:%d:%d".formatted(orderId, rating));
    }
}
