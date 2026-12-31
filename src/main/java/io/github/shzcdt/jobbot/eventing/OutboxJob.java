package io.github.shzcdt.jobbot.eventing;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = {"jobbot.events.kafka-enabled", "jobbot.events.relay-enabled"}, havingValue = "true")
class OutboxJob {

    private final OutboxRelay relay;

    OutboxJob(OutboxRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${jobbot.events.relay-delay:PT1S}")
    void relayBatch() {
        for (int i = 0; i < 32; i++) {
            if (!relay.publishNext()) {
                return;
            }
        }
    }
}
