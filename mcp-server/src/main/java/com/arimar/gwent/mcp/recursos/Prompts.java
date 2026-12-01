package com.arimar.gwent.mcp.recursos;

import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.springaicommunity.mcp.annotation.McpArg;
import org.springaicommunity.mcp.annotation.McpPrompt;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Prompts MCP: instrucciones predefinidas que el usuario elige desde el cliente (en Claude Code aparecen como
 * {@code /mcp__gwent__jugar_partida}). No los invoca Claude solo: son una forma cómoda de arrancar una tarea con las
 * instrucciones correctas.
 *
 * <p>Devuelven un {@link GetPromptResult} con un mensaje de rol USER: si el método devolviera un String, Spring AI lo
 * mandaría como mensaje del asistente, y Claude no lo tomaría como una instrucción del usuario.
 */
@Component
public class Prompts {

    @McpPrompt(name = "jugar_partida", title = "Jugar una partida",
            description = "Instrucciones para jugar una partida completa de Gwent MS con un estilo dado, de principio a fin.")
    public GetPromptResult jugarPartida(
            @McpArg(name = "estilo", description = "agresivo, equilibrado (por defecto) o conservador", required = false) String estilo) {
        return comoUsuario("Jugar una partida", textoJugarPartida(estilo));
    }

    String textoJugarPartida(String estilo) {
        String e = estilo == null || estilo.isBlank() ? "equilibrado" : estilo.trim().toLowerCase(Locale.ROOT);
        String plan = switch (e) {
            case "agresivo" -> """
                    Estilo agresivo: buscá ganar la ronda 1 para obligar al rival a gastar cartas. Jugá fuerte desde el \
                    principio, usá el líder temprano si suma fuerza y no pases mientras vayas perdiendo la ronda si \
                    todavía te quedan cartas buenas.""";
            case "conservador" -> """
                    Estilo conservador: cuidá la ventaja de cartas. En la ronda 1 jugá pocas cartas y pasá apenas el \
                    rival se adelante por mucho; guardá los héroes, el cuerno y la quema para las rondas 2 y 3. Jugá \
                    los espías temprano para robar.""";
            default -> """
                    Estilo equilibrado: jugá para ganar la ronda 1 sin gastar más cartas que el rival. Si vas ganando \
                    por una diferencia cómoda, pasá. Si el rival pasó, superalo con la menor cantidad de cartas \
                    posible. Guardá algo fuerte para la última ronda.""";
        };
        return """
                Jugá una partida de Gwent MS con las tools del servidor "gwent", de principio a fin, sin pedirme \
                confirmación en cada jugada.

                1. Si no conocés las reglas, leé el resource gwent://reglas.
                2. Mirá la partida con ver_partida. Si no tenés una en curso, revisá ver_desafios: aceptá el primer \
                desafío recibido con tu mazo activo de la facción que prefieras (listar_mazos). Si no hay desafíos, \
                avisame y pará.
                3. Si estás en mulligan, cambiá las cartas más flojas (0 a 2) con la tool mulligan.
                4. En cada turno: decidí con la sección "Qué podés hacer" de la mesa y usá exactamente esos \
                parámetros. Después de cada jugada recibís la mesa nueva.
                5. Cuando no te toque, llamá esperar_turno (no ver_partida una y otra vez).
                6. No abandones la partida salvo que yo te lo pida.
                7. Al terminar, contame el resultado y un resumen breve de cada ronda: qué jugaste y por qué.

                %s

                Antes de cada jugada explicá en una línea por qué la elegís.""".formatted(plan);
    }

    @McpPrompt(name = "armar_mazo", title = "Armar un mazo",
            description = "Instrucciones para armar y activar un mazo jugable de una facción con las cartas de la colección.")
    public GetPromptResult armarMazo(
            @McpArg(name = "faccion", description = "REINO_DEL_NORTE, NILFGAARD, MONSTRUOS, SCOIA_TAEL o SKELLIGE", required = true) String faccion) {
        return comoUsuario("Armar un mazo", textoArmarMazo(faccion));
    }

    String textoArmarMazo(String faccion) {
        return """
                Armá un mazo jugable de la facción %s con las tools del servidor "gwent".

                1. Mirá tu colección con ver_coleccion (de esa facción y la neutral) y la lista de mazos con listar_mazos \
                (hay un máximo de 3 por facción).
                2. Elegí al menos 22 unidades, que es el mínimo para activarlo, sin pasar las copias que tenés. Sumá \
                algunas especiales o climas que convengan a la facción.
                3. Elegí un líder de esa facción que tengas en la colección.
                4. Crealo con crear_mazo, activalo con activar_mazo y mostrame la lista final con ver_mazo.
                5. Si te faltan cartas, decime cuáles convendría desbloquear antes de usar desbloquear_cartas.""".formatted(faccion);
    }

    private static GetPromptResult comoUsuario(String descripcion, String texto) {
        return new GetPromptResult(descripcion, List.of(new PromptMessage(Role.USER, new TextContent(texto))));
    }
}
