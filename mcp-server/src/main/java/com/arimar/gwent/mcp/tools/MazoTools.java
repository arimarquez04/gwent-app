package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.dto.Dto.CrearMazo;
import com.arimar.gwent.mcp.bff.dto.Dto.EditarMazo;
import com.arimar.gwent.mcp.bff.dto.Dto.EntradaMazo;
import com.arimar.gwent.mcp.bff.dto.Dto.Mazo;
import com.arimar.gwent.mcp.texto.Formato;
import com.arimar.gwent.mcp.texto.Textos;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Mazos: consulta, crear, editar, activar y borrar. Las reglas (copias que se tienen, cartas de la facción o neutrales,
 * 3 mazos por facción, 22 unidades para activar) las valida el backend; acá solo se arma el pedido y se explica el
 * resultado. Si el backend rechaza algo, Claude recibe su mensaje.
 */
@Component
public class MazoTools {

    private static final ParameterizedTypeReference<Mazo> MAZO = new ParameterizedTypeReference<>() { };
    private static final String BASE = "/api/v1/players/me/mazos";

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
                Formato.mazos(bff.get(BASE, new ParameterizedTypeReference<List<Mazo>>() { })));
    }

    @McpTool(name = "ver_mazo",
            description = "El detalle de un mazo: líder, cada carta con sus copias y su habilidad, y si le faltan unidades para activarlo.",
            annotations = @McpTool.McpAnnotations(title = "Ver mazo", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verMazo(@McpToolParam(description = "Id del mazo (sale de listar_mazos).", required = true) Long mazoId) {
        return Trazabilidad.ejecutar("ver_mazo", () -> Formato.mazo(bff.get(BASE + "/" + mazoId, MAZO)));
    }

    @McpTool(name = "crear_mazo",
            description = "Crea un mazo (inactivo). Usa cartas de tu colección, de la facción del mazo o neutrales, sin pasar las "
                    + "copias que tenés. Máximo 3 mazos por facción. Para jugar hay que activarlo después (activar_mazo), "
                    + "con al menos 22 unidades. El líder tiene que ser de la facción del mazo.",
            annotations = @McpTool.McpAnnotations(title = "Crear mazo", readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public String crearMazo(
            @McpToolParam(description = "Nombre del mazo.", required = true) String nombre,
            @McpToolParam(description = "Facción: REINO_DEL_NORTE, NILFGAARD, MONSTRUOS, SCOIA_TAEL o SKELLIGE.", required = true) String faccion,
            @McpToolParam(description = "Cartas y copias.", required = true) List<CartaEnMazo> cartas,
            @McpToolParam(description = "Opcional: id de catálogo del líder (tipo LIDER, de la misma facción).", required = false) Long liderId) {
        String f = Textos.normalizar(faccion, Textos.FACCIONES.subList(0, 5), "Facción del mazo");
        if (f == null) throw new IllegalArgumentException("Falta la facción del mazo.");
        if (nombre == null || nombre.isBlank()) throw new IllegalArgumentException("Falta el nombre del mazo.");
        List<EntradaMazo> entradas = entradas(cartas);
        return Trazabilidad.ejecutar("crear_mazo", () -> {
            Mazo m = bff.post(BASE, new CrearMazo(nombre.trim(), f, liderId, entradas), MAZO);
            return "Mazo creado.\n" + Formato.mazo(m) + siguientePaso(m);
        });
    }

    @McpTool(name = "editar_mazo",
            description = "Cambia el nombre, el líder o las cartas de un mazo. Lo que no se indique queda igual. Si se pasan "
                    + "cartas, reemplazan TODAS las del mazo. Si un mazo activo queda con menos de 22 unidades, pasa a inactivo.",
            annotations = @McpTool.McpAnnotations(title = "Editar mazo", readOnlyHint = false, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String editarMazo(
            @McpToolParam(description = "Id del mazo.", required = true) Long mazoId,
            @McpToolParam(description = "Opcional: nombre nuevo.", required = false) String nombre,
            @McpToolParam(description = "Opcional: id de catálogo del líder nuevo.", required = false) Long liderId,
            @McpToolParam(description = "Opcional: true para dejar el mazo sin líder.", required = false) Boolean quitarLider,
            @McpToolParam(description = "Opcional: la lista COMPLETA de cartas y copias que va a tener el mazo.", required = false) List<CartaEnMazo> cartas) {
        if (Boolean.TRUE.equals(quitarLider) && liderId != null) {
            throw new IllegalArgumentException("Indicá liderId o quitarLider, no los dos.");
        }
        Long lider = Boolean.TRUE.equals(quitarLider) ? Long.valueOf(-1) : liderId; // -1 = quitar el líder (contrato del BFF)
        List<EntradaMazo> entradas = cartas == null ? null : entradas(cartas);
        String nuevoNombre = nombre == null || nombre.isBlank() ? null : nombre.trim();
        if (nuevoNombre == null && lider == null && entradas == null) {
            throw new IllegalArgumentException("No se indicó nada para cambiar (nombre, liderId, quitarLider o cartas).");
        }
        return Trazabilidad.ejecutar("editar_mazo", () -> {
            Mazo m = bff.put(BASE + "/" + mazoId, new EditarMazo(nuevoNombre, lider, entradas), MAZO);
            return "Mazo actualizado.\n" + Formato.mazo(m) + siguientePaso(m);
        });
    }

    @McpTool(name = "activar_mazo",
            description = "Activa un mazo para poder desafiar o aceptar desafíos con él. Necesita al menos 22 unidades. "
                    + "Solo puede haber un mazo activo por facción: el que estaba activo de esa facción pasa a inactivo.",
            annotations = @McpTool.McpAnnotations(title = "Activar mazo", readOnlyHint = false, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String activarMazo(@McpToolParam(description = "Id del mazo.", required = true) Long mazoId) {
        return Trazabilidad.ejecutar("activar_mazo", () -> {
            Mazo m = bff.patch(BASE + "/" + mazoId + "/activate", null, MAZO);
            return "Mazo [id " + m.id() + "] " + m.nombre() + " activado: ya se puede usar para desafiar o aceptar desafíos.";
        });
    }

    @McpTool(name = "borrar_mazo",
            description = "Borra un mazo. Si ya se jugó alguna partida con él, queda archivado (deja de verse y de contar para el "
                    + "límite de 3 por facción). No se puede deshacer: confirmá con el usuario antes de usarla.",
            annotations = @McpTool.McpAnnotations(title = "Borrar mazo", readOnlyHint = false, destructiveHint = true, idempotentHint = true, openWorldHint = false))
    public String borrarMazo(@McpToolParam(description = "Id del mazo.", required = true) Long mazoId) {
        return Trazabilidad.ejecutar("borrar_mazo", () -> {
            bff.delete(BASE + "/" + mazoId);
            return "Mazo " + mazoId + " borrado.";
        });
    }

    private static List<EntradaMazo> entradas(List<CartaEnMazo> cartas) {
        if (cartas == null || cartas.isEmpty()) {
            throw new IllegalArgumentException("El mazo necesita al menos una carta.");
        }
        List<CartaEnMazo> invalidas = cartas.stream().filter(c -> c.cantidad() < 1).toList();
        if (!invalidas.isEmpty()) {
            throw new IllegalArgumentException("Cada carta necesita al menos 1 copia. Revisá: " + invalidas);
        }
        long repetidas = cartas.stream().map(CartaEnMazo::cartaId).distinct().count();
        if (repetidas != cartas.size()) {
            throw new IllegalArgumentException("Una carta aparece más de una vez: sumá sus copias en una sola entrada.");
        }
        return cartas.stream().map(c -> new EntradaMazo(c.cartaId(), c.cantidad())).toList();
    }

    private static String siguientePaso(Mazo m) {
        if ("ACTIVO".equals(m.estado())) return "";
        return m.totalUnidades() >= Textos.MIN_UNIDADES
                ? "\nEstá inactivo: activalo con activar_mazo para poder jugar."
                : "\nEstá inactivo y le faltan " + (Textos.MIN_UNIDADES - m.totalUnidades()) + " unidades para poder activarlo.";
    }
}
