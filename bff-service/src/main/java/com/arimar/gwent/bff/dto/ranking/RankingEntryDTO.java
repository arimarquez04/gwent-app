package com.arimar.gwent.bff.dto.ranking;

import lombok.Data;

@Data
public class RankingEntryDTO {
    private int posicion;
    private String jugadorId;
    private String apodo;
    private String avatarUrl;
    private int nivel;
    private int victorias;
    private int derrotas;
    private int empates;
    private int totalPartidas;
    private double tasaVictorias;
}
