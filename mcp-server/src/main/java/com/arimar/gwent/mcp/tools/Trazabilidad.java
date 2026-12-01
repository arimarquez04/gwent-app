package com.arimar.gwent.mcp.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Envuelve la ejecución de una tool: le asigna un correlationId ({@code mcp-xxxxxxxx}) que BffHttp manda en todos los
 * pedidos de esa tool, y deja una línea en el log con la tool, el resultado y el tiempo. Así una acción de Claude se
 * sigue en los logs de todos los servicios buscando un solo id.
 */
final class Trazabilidad {

    private static final Logger log = LoggerFactory.getLogger("gwent.mcp.tools");

    private Trazabilidad() {
    }

    static <T> T ejecutar(String tool, Supplier<T> accion) {
        String id = "mcp-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        MDC.put("correlationId", id);
        long t0 = System.nanoTime();
        try {
            T resultado = accion.get();
            log.info("[{}] tool {} OK ({} ms)", id, tool, (System.nanoTime() - t0) / 1_000_000);
            return resultado;
        } catch (RuntimeException e) {
            log.warn("[{}] tool {} con error ({} ms): {}", id, tool, (System.nanoTime() - t0) / 1_000_000, e.getMessage());
            throw e;
        } finally {
            MDC.remove("correlationId");
        }
    }
}
