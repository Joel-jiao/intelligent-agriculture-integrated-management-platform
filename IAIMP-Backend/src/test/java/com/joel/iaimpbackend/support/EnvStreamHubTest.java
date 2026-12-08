package com.joel.iaimpbackend.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.joel.iaimpbackend.entity.EnvReading;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EnvStreamHubTest {

    static class CapturingEmitter extends SseEmitter {
        int sends;

        CapturingEmitter() {
            super(0L);
        }

        @Override
        public void send(SseEventBuilder builder) {
            sends++;
        }
    }

    static class FailingEmitter extends SseEmitter {
        FailingEmitter() {
            super(0L);
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            throw new IOException("client gone");
        }
    }

    @Test
    void broadcastRespectsPlotScopeAndRemovesFailedSubscribers() {
        EnvStreamHub hub = new EnvStreamHub(new ObjectMapper().findAndRegisterModules());
        CapturingEmitter allPlots = new CapturingEmitter();
        CapturingEmitter plotTwoOnly = new CapturingEmitter();
        hub.subscribe(allPlots, null);
        hub.subscribe(plotTwoOnly, Set.of(2L));
        assertThat(hub.size()).isEqualTo(2);

        hub.broadcast(reading(1L, 1L));
        assertThat(allPlots.sends).isEqualTo(1);
        assertThat(plotTwoOnly.sends).isZero();

        hub.broadcast(reading(2L, 2L));
        assertThat(allPlots.sends).isEqualTo(2);
        assertThat(plotTwoOnly.sends).isEqualTo(1);

        hub.subscribe(new FailingEmitter(), null);
        assertThat(hub.size()).isEqualTo(3);
        hub.broadcast(reading(3L, 3L));
        assertThat(hub.size()).isEqualTo(2);

        hub.completeAll();
        assertThat(hub.size()).isZero();
    }

    private EnvReading reading(long id, long plotId) {
        EnvReading reading = new EnvReading();
        reading.setId(id);
        reading.setDeviceId(1L);
        reading.setPlotId(plotId);
        reading.setCollectedAt(java.time.LocalDateTime.of(2026, 12, 8, 10, 0));
        reading.setTemperature(new BigDecimal("25.5"));
        return reading;
    }
}
