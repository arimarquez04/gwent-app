package com.arimar.gwent.jugadorservice.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class MatchResultRequest {
    private UUID jugadorUnoId;
    private UUID jugadorDosId;
    private UUID ganadorId;   // null when empate=true
    private boolean empate;

    /**
     * Partida de origen. Si viene, el resultado se registra una sola vez aunque se reenvíe (DT-11).
     * null solo para clientes anteriores: se suma sin deduplicar.
     */
    private Long partidaId;
}
