package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.dto.Dto.Mazo;
import com.arimar.gwent.mcp.texto.Formato;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.util.List;

/** Consulta de mazos (crear, editar y activar llegan en la fase 3). */
@Component
public class MazoTools {

    private final BffClient bff;

    public MazoTools(BffClient bff) {
        this.bff = bff;
    }

    @McpTool(name = "listar_mazos",
            description = "Los mazos del jugador: id, nombre, facción, si está ACTIVO, líder y cuántas unidades tiene "
                    + "(hacen falta 22 para activarlo; para desafiar o aceptar un desafío se usa un mazo activo).",
            annotations = @McpTool.McpAnnotations(title = "Listar mazos", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String listarMazos() {
        return Trazabilidad.ejecutar("listar_mazos", () ->
                Formato.mazos(bff.get("/api/v1/players/me/mazos", new ParameterizedTypeReference<List<Mazo>>() { })));
    }

    @McpTool(name = "ver_mazo",
            description = "El detalle de un mazo: líder, cada carta con sus copias y su habilidad, y si le faltan unidades para activarlo.",
            annotations = @McpTool.McpAnnotations(title = "Ver mazo", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verMazo(@McpToolParam(description = "Id del mazo (sale de listar_mazos).", required = true) Long mazoId) {
        return Trazabilidad.ejecutar("ver_mazo", () ->
                Formato.mazo(bff.get("/api/v1/players/me/mazos/" + mazoId, new ParameterizedTypeReference<Mazo>() { })));
    }
}
