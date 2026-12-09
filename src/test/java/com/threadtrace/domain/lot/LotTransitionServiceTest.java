package com.threadtrace.domain.lot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LotTransitionServiceTest {
    private final LotTransitionService service = new LotTransitionService();

    @Test
    void validTransitionsFollowLifecycle() {
        assertThat(service.transition("CREATED", LotAction.RECEIVE).code()).isEqualTo("ACTIVE");
        assertThat(service.transition("ACTIVE", LotAction.CUT).code()).isEqualTo("ACTIVE");
        assertThat(service.transition("ACTIVE", LotAction.PACK).code()).isEqualTo("PACKED");
        assertThat(service.transition("PACKED", LotAction.SHIP).code()).isEqualTo("SHIPPED");
        assertThat(service.transition("SHIPPED", LotAction.CORRECT).code()).isEqualTo("SHIPPED");
        assertThat(service.transition("SHIPPED", LotAction.CLOSE).code()).isEqualTo("CLOSED");
        assertThat(service.transition("QUARANTINED", LotAction.RELEASE).code()).isEqualTo("ACTIVE");
    }

    @Test
    void shippedAndClosedLotsRejectProduction() {
        assertThatThrownBy(() -> service.transition("SHIPPED", LotAction.CUT))
                .isInstanceOf(InvalidLotTransitionException.class);
        assertThatThrownBy(() -> service.transition("CLOSED", LotAction.CORRECT))
                .isInstanceOf(InvalidLotTransitionException.class);
        assertThatThrownBy(() -> service.transition("CLOSED", LotAction.SEW))
                .isInstanceOf(InvalidLotTransitionException.class);
    }
}
