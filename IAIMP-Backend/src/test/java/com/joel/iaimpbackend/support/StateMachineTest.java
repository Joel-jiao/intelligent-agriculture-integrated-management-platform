package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StateMachineTest {

    private final StateMachine machine = new StateMachine();

    @Test
    void allowsValidTransition() {
        assertDoesNotThrow(() -> machine.assertTransition("workOrders", "待接单", "进行中"));
        assertDoesNotThrow(() -> machine.assertTransition("workOrders", "待验收", "已完成"));
    }

    @Test
    void rejectsInvalidTransition() {
        assertThrows(ApiException.class,
                () -> machine.assertTransition("workOrders", "已完成", "待接单"));
        assertThrows(ApiException.class,
                () -> machine.assertTransition("alarms", "已归档", "待确认"));
    }

    @Test
    void allowsSameState() {
        assertDoesNotThrow(() -> machine.assertTransition("alarms", "待确认", "待确认"));
    }

    @Test
    void allowsUnknownFrom() {
        assertDoesNotThrow(() -> machine.assertTransition("workOrders", "未知状态", "进行中"));
    }

    @Test
    void ungovernedTablePasses() {
        assertDoesNotThrow(() -> machine.assertTransition("users", "a", "b"));
    }
}
