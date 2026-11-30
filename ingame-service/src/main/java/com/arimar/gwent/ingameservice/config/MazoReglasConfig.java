package com.arimar.gwent.ingameservice.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Reglas de armado de mazos configurables por entorno (gwent.mazos.*).
 */
@Data
@Component
@ConfigurationProperties("gwent.mazos")
public class MazoReglasConfig {

    /**
     * Mínimo de copias de cartas UNIDAD para activar un mazo y para jugarlo.
     * El valor de diseño es 22, pero con el catálogo actual ninguna facción llega a 22 respetando las copias
     * máximas (la mejor llega a 20 y la peor a 10). application.yml lo fija en 10 hasta que crezca el catálogo (DT-14).
     */
    private int minUnidades = 22;
}
