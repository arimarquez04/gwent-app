package com.arimar.gwent.rankingservice.dto;

import lombok.Builder;
import lombok.Data;

import java.util.UUID;

@Data
@Builder
public class RankingEntryDTO {
    private int posicion;
    private UUID jugadorId;
    private String apodo;
    private String avatarUrl;
    private int nivel;
    private int victorias;
    private int derrotas;
    private int empates;
    private int totalPartidas;
    private double tasaVictorias;
}
