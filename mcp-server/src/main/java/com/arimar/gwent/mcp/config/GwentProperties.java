package com.arimar.gwent.mcp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración del servidor MCP (prefijo {@code gwent} en application.yml).
 *
 * <p>Las credenciales llegan por variables de entorno ({@code GWENT_IDENTIFIER}, {@code GWENT_PASSWORD}) que se
 * declaran al registrar el servidor en Claude Code: nunca pasan por el chat ni quedan en el código.
 *
 * @param bffUrl     URL del BFF (por defecto http://localhost:8080)
 * @param identifier usuario, email o gameId#tag de la cuenta con la que juega esta instancia
 * @param password   clave de esa cuenta
 */
@ConfigurationProperties(prefix = "gwent")
public record GwentProperties(String bffUrl, String identifier, String password) {

    public GwentProperties {
        if (bffUrl == null || bffUrl.isBlank()) {
            bffUrl = "http://localhost:8080";
        }
        bffUrl = bffUrl.replaceAll("/+$", "");
    }

    public boolean tieneCredenciales() {
        return identifier != null && !identifier.isBlank() && password != null && !password.isBlank();
    }

    /** Nunca muestra la clave (los records la incluirían en toString). */
    @Override
    public String toString() {
        return "GwentProperties[bffUrl=" + bffUrl + ", identifier=" + identifier + ", password=***]";
    }
}
