package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.Apodos;
import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.BffException;
import com.arimar.gwent.mcp.bff.SesionJugador;
import com.arimar.gwent.mcp.bff.dto.Dto.Partida;
import com.arimar.gwent.mcp.texto.Formato;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/** Consulta de la partida (jugar, pasar, líder y esperar turno llegan en la fase 4). */
@Component
public class PartidaTools {

    private static final ParameterizedTypeReference<Partida> PARTIDA = new ParameterizedTypeReference<>() { };

    private final BffClient bff;
    private final SesionJugador sesion;
    private final Apodos apodos;

    public PartidaTools(BffClient bff, SesionJugador sesion, Apodos apodos) {
        this.bff = bff;
        this.sesion = sesion;
        this.apodos = apodos;
    }

    @McpTool(name = "ver_partida",
            description = "El estado de una partida: de quién es el turno, vidas, fuerza, las tres filas de cada lado, el clima, "
                    + "tu mano (con el id de cada carta, que es el que se usa para jugarla), los cementerios y las rondas jugadas. "
                    + "Sin partidaId muestra la partida en curso del jugador.",
            annotations = @McpTool.McpAnnotations(title = "Ver partida", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verPartida(
            @McpToolParam(description = "Opcional: id de una partida (también terminada). Sin él, la partida en curso.", required = false) Long partidaId) {
        return Trazabilidad.ejecutar("ver_partida", () -> {
            Partida p;
            try {
                p = bff.get(partidaId == null ? "/api/v1/partidas/activa" : "/api/v1/partidas/" + partidaId, PARTIDA);
            } catch (BffException e) {
                if (partidaId == null && e.status() == 404) {
                    // No es un error: es la respuesta. Una partida empieza cuando se acepta un desafío.
                    return "No tenés ninguna partida en curso. Una partida empieza cuando alguien acepta un desafío tuyo "
                            + "o vos aceptás uno (ver_desafios).";
                }
                throw e;
            }
            return Formato.partida(p, sesion.jugador().gameIdTag(), apodos.de(p.oponente().jugadorId()));
        });
    }
}
