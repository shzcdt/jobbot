package io.github.shzcdt.jobbot.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.shzcdt.jobbot.eventing.OrderEventMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = {"jobbot.events.kafka-enabled", "jobbot.events.consumer-enabled"}, havingValue = "true")
class KafkaNotificationConsumer {

    private final ObjectMapper mapper;
    private final NotificationDelivery delivery;

    KafkaNotificationConsumer(ObjectMapper mapper, NotificationDelivery delivery) {
        this.mapper = mapper;
        this.delivery = delivery;
    }

    @KafkaListener(topics = "${jobbot.events.topic:jobbot.orders.v1}", id = "jobbot-notifications",
            groupId = "${jobbot.events.consumer-group:jobbot-notifications-v1}")
    public void consume(String json) {
        OrderEventMessage event = OrderEventMessage.deserialize(mapper, json);
        NotificationMessages.render(event).forEach(message -> delivery.deliver(event.eventId(), message));
    }
}
