package io.github.shzcdt.jobbot.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OrderTransitionsTest {

    @Test
    void happyPathChainIsAllowed() {
        assertThat(OrderTransitions.canTransition(OrderStatus.DRAFT, OrderStatus.PUBLISHED)).isTrue();
        assertThat(OrderTransitions.canTransition(OrderStatus.PUBLISHED, OrderStatus.ASSIGNED)).isTrue();
        assertThat(OrderTransitions.canTransition(OrderStatus.ASSIGNED, OrderStatus.IN_WORK)).isTrue();
        assertThat(OrderTransitions.canTransition(OrderStatus.IN_WORK, OrderStatus.DELIVERED)).isTrue();
        assertThat(OrderTransitions.canTransition(OrderStatus.DELIVERED, OrderStatus.COMPLETED)).isTrue();
    }

    @Test
    void terminalStatesAreFrozen() {
        for (OrderStatus terminal : new OrderStatus[]{
                OrderStatus.COMPLETED, OrderStatus.CANCELLED, OrderStatus.EXPIRED, OrderStatus.DISPUTED}) {
            assertThat(OrderTransitions.canTransition(terminal, OrderStatus.PUBLISHED)).isFalse();
        }
    }

    @Test
    void skipsAreForbidden() {
        assertThat(OrderTransitions.canTransition(OrderStatus.DRAFT, OrderStatus.IN_WORK)).isFalse();
        assertThat(OrderTransitions.canTransition(OrderStatus.PUBLISHED, OrderStatus.COMPLETED)).isFalse();
        assertThat(OrderTransitions.canTransition(OrderStatus.ASSIGNED, OrderStatus.DELIVERED)).isFalse();
    }

    @Test
    void requireThrowsOnInvalidTransition() {
        assertThatThrownBy(() -> OrderTransitions.require(OrderStatus.COMPLETED, OrderStatus.PUBLISHED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("COMPLETED");
    }
}
