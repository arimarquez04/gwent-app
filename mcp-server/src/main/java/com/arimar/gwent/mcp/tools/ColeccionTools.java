package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.dto.Dto.Carta;
import com.arimar.gwent.mcp.bff.dto.Dto.CartaJugador;
import com.arimar.gwent.mcp.texto.Formato;
import com.arimar.gwent.mcp.texto.Textos;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Colección propia y catálogo. Solo lectura. Los filtros se aplican acá y no en el BFF: el catálogo entero son menos
 * de 100 cartas, y así el filtro acepta lo que escriba Claude ("reino del norte", "Scoia'tael").
 */
@Component
public class ColeccionTools {

    private static final String DESC_FACCION = "Opcional: REINO_DEL_NORTE, NILFGAARD, MONSTRUOS, SCOIA_TAEL, SKELLIGE o NEUTRAL.";
    private static final String DESC_TIPO = "Opcional: UNIDAD, ESPECIAL, CLIMA o LIDER.";

    private final BffClient bff;

    public ColeccionTools(BffClient bff) {
        this.bff = bff;
    }

    @McpTool(name = "ver_coleccion",
            description = "Las cartas que tiene el jugador, con cuántas copias de cada una. Solo estas se pueden poner en un mazo "
                    + "(un mazo usa cartas de su facción y neutrales). Se puede filtrar por facción y tipo.",
            annotations = @McpTool.McpAnnotations(title = "Ver colección", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verColeccion(@McpToolParam(description = DESC_FACCION, required = false) String faccion,
                               @McpToolParam(description = DESC_TIPO, required = false) String tipo) {
        String f = Textos.normalizar(faccion, Textos.FACCIONES, "Facción");
        String t = Textos.normalizar(tipo, Textos.TIPOS, "Tipo");
        return Trazabilidad.ejecutar("ver_coleccion", () -> {
            List<CartaJugador> mias = bff.get("/api/v1/players/me/cards", new ParameterizedTypeReference<List<CartaJugador>>() { });
            List<CartaJugador> filtradas = mias.stream().filter(cj -> coincide(cj.carta(), f, t)).toList();
            return Formato.coleccion(filtradas, filtro(f, t));
        });
    }

    @McpTool(name = "ver_catalogo",
            description = "Todas las cartas del juego, con su habilidad explicada y cuántas copias tiene el jugador de cada una "
                    + "(0 = sin desbloquear). Conviene filtrar por facción o tipo: el catálogo completo es largo.",
            annotations = @McpTool.McpAnnotations(title = "Ver catálogo", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verCatalogo(@McpToolParam(description = DESC_FACCION, required = false) String faccion,
                              @McpToolParam(description = DESC_TIPO, required = false) String tipo) {
        String f = Textos.normalizar(faccion, Textos.FACCIONES, "Facción");
        String t = Textos.normalizar(tipo, Textos.TIPOS, "Tipo");
        return Trazabilidad.ejecutar("ver_catalogo", () -> {
            List<Carta> catalogo = bff.get("/api/v1/cards", new ParameterizedTypeReference<List<Carta>>() { });
            List<CartaJugador> mias = bff.get("/api/v1/players/me/cards", new ParameterizedTypeReference<List<CartaJugador>>() { });
            Map<Long, Integer> copias = mias.stream().collect(Collectors.toMap(cj -> cj.carta().id(), CartaJugador::cantidad, Integer::sum));
            List<Carta> filtradas = catalogo.stream().filter(c -> coincide(c, f, t)).toList();
            return Formato.catalogo(filtradas, copias, filtro(f, t));
        });
    }

    private static boolean coincide(Carta c, String faccion, String tipo) {
        return (faccion == null || faccion.equals(c.faccion())) && (tipo == null || tipo.equals(c.tipo()));
    }

    /** " (Monstruos, unidad)" para el encabezado; vacío sin filtros. */
    private static String filtro(String faccion, String tipo) {
        if (faccion == null && tipo == null) return "";
        return " (" + java.util.stream.Stream.of(faccion != null ? Textos.faccion(faccion) : null, tipo != null ? tipo.toLowerCase() : null)
                .filter(java.util.Objects::nonNull).collect(Collectors.joining(", ")) + ")";
    }
}
