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

    @McpTool(name = "desbloquear_cartas",
            description = "Desbloquea copias de cartas del catálogo para la colección del jugador (gratis). Cada carta tiene un "
                    + "máximo de copias: lo que pase de ese máximo se ignora. Devuelve cuántas copias quedaron de cada una.",
            annotations = @McpTool.McpAnnotations(title = "Desbloquear cartas", readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public String desbloquearCartas(
            @McpToolParam(description = "Ids de catálogo de las cartas (el [id N] de ver_catalogo). Sin repetir.", required = true) List<Long> cartaIds,
            @McpToolParam(description = "Cuántas copias agregar de cada una (1 a 3, por defecto 1).", required = false) Integer copias) {
        if (cartaIds == null || cartaIds.isEmpty()) {
            throw new IllegalArgumentException("Indicá al menos una carta (cartaIds).");
        }
        List<Long> ids = cartaIds.stream().distinct().toList();
        int veces = copias == null ? 1 : Math.max(1, Math.min(3, copias));
        return Trazabilidad.ejecutar("desbloquear_cartas", () -> {
            Map<Long, Carta> catalogo = bff.get("/api/v1/cards", new ParameterizedTypeReference<List<Carta>>() { }).stream()
                    .collect(Collectors.toMap(Carta::id, c -> c));
            List<Long> inexistentes = ids.stream().filter(id -> !catalogo.containsKey(id)).toList();
            if (!inexistentes.isEmpty()) {
                throw new IllegalArgumentException("Estas cartas no existen en el catálogo: " + inexistentes + ". Los ids salen de ver_catalogo.");
            }
            // El backend da 404 si un id se repite en el mismo pedido: se manda un pedido por copia, con ids distintos.
            for (int i = 0; i < veces; i++) {
                bff.post("/api/v1/players/me/cards", new com.arimar.gwent.mcp.bff.dto.Dto.Desbloquear(ids),
                        new ParameterizedTypeReference<List<CartaJugador>>() { });
            }
            Map<Long, Integer> tengo = bff.get("/api/v1/players/me/cards", new ParameterizedTypeReference<List<CartaJugador>>() { }).stream()
                    .collect(Collectors.toMap(cj -> cj.carta().id(), CartaJugador::cantidad, Integer::sum));
            StringBuilder sb = new StringBuilder("Listo. Copias en tu colección:\n");
            ids.forEach(id -> {
                Carta c = catalogo.get(id);
                int n = tengo.getOrDefault(id, 0);
                sb.append("  [id ").append(id).append("] ").append(c.nombre()).append(": ").append(n).append(" de ").append(c.maxCopias())
                        .append(n >= c.maxCopias() ? " (completa)" : "").append('\n');
            });
            return sb.toString().stripTrailing();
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
