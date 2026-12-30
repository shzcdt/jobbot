package io.github.shzcdt.jobbot.eventing;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "jobbot.events.kafka-enabled", havingValue = "true")
class OrderTopics {

    @Bean
    NewTopic orderEvents(@Value("${jobbot.events.topic:jobbot.orders.v1}") String topic,
                        @Value("${jobbot.events.replication-factor:1}") int replicas) {
        return TopicBuilder.name(topic).partitions(3).replicas(replicas).build();
    }

    @Bean
    NewTopic failedOrderEvents(@Value("${jobbot.events.topic:jobbot.orders.v1}") String topic,
                              @Value("${jobbot.events.replication-factor:1}") int replicas) {
        return TopicBuilder.name(topic + ".DLT").partitions(3).replicas(replicas).build();
    }
}
