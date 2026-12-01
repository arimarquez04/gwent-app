package com.arimar.gwent.authservice.config.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gwent.jwt")
public record JWTConfigurationProperties(
        String issuer,
        String audience,
        long ttlSeconds,
        String privateKeyPem,
        String publicKeyPem,
        /** Si no existe ninguna de las dos claves (y son rutas de archivo), genera un par nuevo al arrancar. */
        boolean generateIfMissing
) {}
