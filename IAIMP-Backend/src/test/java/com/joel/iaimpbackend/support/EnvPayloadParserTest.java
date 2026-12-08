package com.joel.iaimpbackend.support;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class EnvPayloadParserTest {

    @Test
    void parsesValidPayloadAndDropsMalformedOrEmptyOnes() {
        Optional<EnvPayloadParser.Payload> parsed = EnvPayloadParser.parse(
                "{\"temperature\":25.5,\"humidity\":\"60\",\"co2\":520,"
                        + "\"collectedAt\":\"2026-12-08 10:00:00\",\"unknown\":1}");
        assertThat(parsed).isPresent();
        EnvPayloadParser.Payload payload = parsed.orElseThrow();
        assertThat(payload.temperature()).isEqualByComparingTo(new BigDecimal("25.5"));
        assertThat(payload.humidity()).isEqualByComparingTo(new BigDecimal("60"));
        assertThat(payload.co2()).isEqualByComparingTo(new BigDecimal("520"));
        assertThat(payload.collectedAt()).isEqualTo(LocalDateTime.of(2026, 12, 8, 10, 0, 0));

        EnvPayloadParser.Payload invalidTime = EnvPayloadParser.parse(
                "{\"temperature\":20,\"collectedAt\":\"2026/12/08 10:00\"}").orElseThrow();
        assertThat(invalidTime.collectedAt()).isNull();

        assertThat(EnvPayloadParser.parse(null)).isEmpty();
        assertThat(EnvPayloadParser.parse("   ")).isEmpty();
        assertThat(EnvPayloadParser.parse("not-json")).isEmpty();
        assertThat(EnvPayloadParser.parse("[1,2,3]")).isEmpty();
        assertThat(EnvPayloadParser.parse("{\"temperature\":\"abc\",\"humidity\":null}")).isEmpty();
        assertThat(EnvPayloadParser.parse("{\"unknown\":1}")).isEmpty();

        String oversized = "{\"temperature\":" + "1".repeat(EnvPayloadParser.MAX_PAYLOAD_LENGTH) + "}";
        assertThat(EnvPayloadParser.parse(oversized)).isEmpty();
    }
}
