package com.arimar.gwent.ingameservice.dto;

import com.arimar.gwent.ingameservice.domain.enums.EstadoPartida;
import lombok.Builder;
import lombok.Data;

import java.util.UUID;

/**
 * Resultado de una partida, sin el estado del tablero. Lo usa jugador-service para verificar un resultado antes de
 * sumarlo a las estadísticas (DT-13): ingame-service es la fuente de verdad.
 */
@Data
@Builder
public class ResultadoPartidaDTO {
    private Long partidaId;
    private EstadoPartida estado;
    private UUID jugadorUnoId;
    private UUID jugadorDosId;
    private UUID ganadorId;
    private boolean empate;
    private UUID abandonadaPor;
}
