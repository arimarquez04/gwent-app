package com.arimar.gwent.mcp.tools;

import org.springaicommunity.mcp.annotation.McpTool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Tool mínima para comprobar la conexión entre Claude y el servidor (Fase 0 del plan, docs/plan-mcp-server.md).
 *
 * <p>Así se declara una tool: un método público en un bean de Spring con {@code @McpTool}. El {@code name} es como la
 * ve Claude, la {@code description} es lo que lee para decidir cuándo usarla, y {@code annotations} le da pistas al
 * cliente (por ejemplo, que no modifica nada y no necesita confirmación).
 */
@Component
public class PingTool {

    private final String version;
    private final Clock clock;

    public PingTool(@Value("${spring.ai.mcp.server.version}") String version, Clock clock) {
        this.version = version;
        this.clock = clock;
    }

    @McpTool(
            name = "ping",
            description = "Comprueba que el servidor MCP de Gwent MS responde. Devuelve su versión y la hora local. "
                    + "No consulta la aplicación ni necesita sesión.",
            annotations = @McpTool.McpAnnotations(
                    title = "Ping",
                    readOnlyHint = true,
                    destructiveHint = false,
                    idempotentHint = true,
                    openWorldHint = false))
    public String ping() {
        String hora = LocalDateTime.now(clock).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        return "pong: gwent-mcp " + version + " activo (" + hora + ")";
    }
}
