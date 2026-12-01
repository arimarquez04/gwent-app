package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.Apodos;
import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.dto.Dto.Mazo;
import com.arimar.gwent.mcp.bff.dto.Dto.Solicitud;
import com.arimar.gwent.mcp.texto.Formato;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Consulta de desafíos (desafiar, aceptar, rechazar y cancelar llegan en la fase 3). */
@Component
public class DesafioTools {

    private static final ParameterizedTypeReference<List<Solicitud>> SOLICITUDES = new ParameterizedTypeReference<>() { };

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
}
