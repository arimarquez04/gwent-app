package com.arimar.gwent.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Servidor MCP de Gwent MS.
 *
 * <p>Claude Code lo arranca como proceso hijo ({@code java -jar gwent-mcp.jar}) y le habla por stdin/stdout con
 * JSON-RPC (transporte stdio). Por eso no levanta servidor web y no escribe nada en la consola: cualquier texto en
 * stdout que no sea del protocolo corta la conexión. Los logs van a un archivo (ver application.yml).
 *
 * <p>Las tools son métodos anotados con {@code @McpTool} en beans de Spring (paquete {@code tools}): Spring AI los
 * encuentra al arrancar, arma el JSON Schema de sus parámetros y los publica en {@code tools/list}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class GwentMcpApplication {

    public static void main(String[] args) {
        SpringApplication.run(GwentMcpApplication.class, args);
    }
}
