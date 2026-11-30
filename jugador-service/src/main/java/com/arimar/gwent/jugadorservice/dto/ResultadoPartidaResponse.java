package com.arimar.gwent.jugadorservice.dto;

import lombok.Data;

import java.util.UUID;

/** Respuesta de GET /ingame/v1/partidas/{id}/resultado: la verdad sobre el resultado de una partida (DT-13). */
@Data
public class ResultadoPartidaResponse {
    private Long partidaId;
    private String estado;          // MULLIGAN, EN_CURSO, TERMINADA
    private UUID jugadorUnoId;
    private UUID jugadorDosId;
    private UUID ganadorId;
    private boolean empate;
    private UUID abandonadaPor;
}
