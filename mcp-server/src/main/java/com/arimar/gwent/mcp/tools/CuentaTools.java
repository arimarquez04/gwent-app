package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.BffException;
import com.arimar.gwent.mcp.bff.SesionJugador;
import com.arimar.gwent.mcp.bff.dto.Dto.Perfil;
import com.arimar.gwent.mcp.bff.dto.Dto.RankingEntry;
import com.arimar.gwent.mcp.texto.Formato;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.util.List;

/** Perfil y ranking. Solo lectura. */
@Component
public class CuentaTools {

    private final BffClient bff;
    private final SesionJugador sesion;

    public CuentaTools(BffClient bff, SesionJugador sesion) {
        this.bff = bff;
        this.sesion = sesion;
    }

    @McpTool(name = "ver_perfil",
            description = "Perfil del jugador de esta sesión: apodo, gameId#tag, nivel, victorias, derrotas, empates y puesto en el ranking.",
            annotations = @McpTool.McpAnnotations(title = "Ver perfil", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verPerfil() {
        return Trazabilidad.ejecutar("ver_perfil", () -> {
            Perfil perfil = bff.get("/api/players/me", new ParameterizedTypeReference<Perfil>() { });
            RankingEntry ranking;
            try {
                ranking = bff.get("/api/v1/ranking/me", new ParameterizedTypeReference<RankingEntry>() { });
            } catch (BffException e) {
                ranking = null; // sin partidas jugadas todavía no figura en el ranking
            }
            return Formato.perfil(perfil, sesion.jugador().gameIdTag(), ranking);
        });
    }

    @McpTool(name = "ver_ranking",
            description = "Ranking global de jugadores por victorias. Muestra el jugadorId de cada uno: es lo que se usa para desafiarlo.",
            annotations = @McpTool.McpAnnotations(title = "Ver ranking", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verRanking(
            @McpToolParam(description = "Cuántos jugadores mostrar (1 a 100, por defecto 20).", required = false) Integer cantidad) {
        int top = cantidad == null ? 20 : Math.max(1, Math.min(100, cantidad));
        return Trazabilidad.ejecutar("ver_ranking", () -> {
            List<RankingEntry> filas = bff.get("/api/v1/ranking/leaderboard?top=" + top, new ParameterizedTypeReference<List<RankingEntry>>() { });
            return Formato.ranking(filas, sesion.jugador().userId());
        });
    }
}
