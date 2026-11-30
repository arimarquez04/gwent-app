package com.arimar.gwent.ingameservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Random;

/**
 * Fuente de aleatoriedad del juego (turno inicial, robos, mulligan, revelar mano).
 * Se publica como bean para que los tests puedan inyectar un {@link Random} con semilla fija.
 */
@Configuration
public class RandomConfig {

    @Bean
    public Random gameRandom() {
        return new Random();
    }
}
