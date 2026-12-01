package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.Apodos;
import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.dto.Dto.Aceptar;
import com.arimar.gwent.mcp.bff.dto.Dto.Desafiar;
import com.arimar.gwent.mcp.bff.dto.Dto.Mazo;
import com.arimar.gwent.mcp.bff.dto.Dto.Solicitud;
import com.arimar.gwent.mcp.texto.Formato;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Desafíos: consultar, desafiar, aceptar, rechazar y cancelar. */
@Component
public class DesafioTools {

    private static final ParameterizedTypeReference<List<Solicitud>> SOLICITUDES = new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<Solicitud> SOLICITUD = new ParameterizedTypeReference<>() { };

    private final BffClient bff;
    private final Apodos apodos;

    public DesafioTools(BffClient bff, Apodos apodos) {
        this.bff = bff;
        this.apodos = apodos;
    }

    @McpTool(name = "ver_desafios",
            description = "Desafíos pendientes: los que recibió el jugador (se pueden aceptar o rechazar) y los que envió "
                    + "(se pueden cancelar), con el apodo del otro jugador y el id de cada desafío.",
            annotations = @McpTool.McpAnnotations(title = "Ver desafíos", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verDesafios() {
        return Trazabilidad.ejecutar("ver_desafios", () -> {
            List<Solicitud> recibidas = bff.get("/api/v1/solicitudes/recibidas", SOLICITUDES);
            List<Solicitud> enviadas = bff.get("/api/v1/solicitudes/enviadas", SOLICITUDES);
            Map<String, String> nombres = apodos.de(Stream.concat(
                    recibidas.stream().map(Solicitud::jugadorCreadorId),
                    enviadas.stream().map(Solicitud::jugadorOponenteId)).distinct().toList());
            Map<Long, String> misMazos = enviadas.isEmpty() ? Map.of()
                    : bff.get("/api/v1/players/me/mazos", new ParameterizedTypeReference<List<Mazo>>() { }).stream()
                    .collect(Collectors.toMap(Mazo::id, Mazo::nombre));
            return Formato.desafios(recibidas, enviadas, nombres, misMazos);
        });
    }

    @McpTool(name = "desafiar",
            description = "Desafía a otro jugador con uno de tus mazos activos. La partida empieza cuando el otro acepta "
                    + "(con su propio mazo). El jugadorId del rival sale de ver_ranking.",
            annotations = @McpTool.McpAnnotations(title = "Desafiar", readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public String desafiar(
            @McpToolParam(description = "jugadorId del rival (de ver_ranking).", required = true) String jugadorId,
            @McpToolParam(description = "Id de tu mazo activo con el que vas a jugar (de listar_mazos).", required = true) Long mazoId) {
        return Trazabilidad.ejecutar("desafiar", () -> {
            Solicitud s = bff.post("/api/v1/solicitudes", new Desafiar(jugadorId, mazoId), SOLICITUD);
            return "Desafío [id " + s.id() + "] enviado a " + apodos.de(s.jugadorOponenteId()) + ". La partida empieza cuando lo acepte: "
                    + "revisá con ver_desafios o ver_partida. Se puede cancelar con cancelar_desafio mientras esté pendiente.";
        });
    }

    @McpTool(name = "aceptar_desafio",
            description = "Acepta un desafío recibido con uno de tus mazos activos: la partida empieza enseguida, en la fase de "
                    + "mulligan. Solo se puede tener una partida en curso a la vez.",
            annotations = @McpTool.McpAnnotations(title = "Aceptar desafío", readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public String aceptarDesafio(
            @McpToolParam(description = "Id del desafío (de ver_desafios).", required = true) Long desafioId,
            @McpToolParam(description = "Id de tu mazo activo para esta partida (de listar_mazos).", required = true) Long mazoId) {
        return Trazabilidad.ejecutar("aceptar_desafio", () -> {
            Solicitud s = bff.post("/api/v1/solicitudes/" + desafioId + "/aceptar", new Aceptar(mazoId), SOLICITUD);
            return "Desafío aceptado: empezó la partida " + s.partidaId() + " contra " + apodos.de(s.jugadorCreadorId())
                    + ". Está en mulligan: mirá tu mano con ver_partida.";
        });
    }

    @McpTool(name = "rechazar_desafio",
            description = "Rechaza un desafío recibido.",
            annotations = @McpTool.McpAnnotations(title = "Rechazar desafío", readOnlyHint = false, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String rechazarDesafio(@McpToolParam(description = "Id del desafío (de ver_desafios).", required = true) Long desafioId) {
        return Trazabilidad.ejecutar("rechazar_desafio", () -> {
            Solicitud s = bff.post("/api/v1/solicitudes/" + desafioId + "/rechazar", null, SOLICITUD);
            return "Rechazaste el desafío de " + apodos.de(s.jugadorCreadorId()) + ".";
        });
    }

    @McpTool(name = "cancelar_desafio",
            description = "Cancela un desafío que enviaste y todavía no fue aceptado.",
            annotations = @McpTool.McpAnnotations(title = "Cancelar desafío", readOnlyHint = false, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String cancelarDesafio(@McpToolParam(description = "Id del desafío (de ver_desafios).", required = true) Long desafioId) {
        return Trazabilidad.ejecutar("cancelar_desafio", () -> {
            Solicitud s = bff.post("/api/v1/solicitudes/" + desafioId + "/cancelar", null, SOLICITUD);
            return "Cancelaste el desafío a " + apodos.de(s.jugadorOponenteId()) + ".";
        });
    }
}
