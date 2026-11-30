package com.arimar.gwent.mcp.tools;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class PingToolTest {

    @Test
    void responde_con_version_y_hora() {
        Clock fijo = Clock.fixed(Instant.parse("2026-11-30T21:15:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));

        String respuesta = new PingTool("0.1.0", fijo).ping();

        assertThat(respuesta).isEqualTo("pong: gwent-mcp 0.1.0 activo (2026-11-30 18:15:00)");
    }
}
