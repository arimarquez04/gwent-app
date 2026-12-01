package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.Apodos;
import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.BffException;
import com.arimar.gwent.mcp.bff.SesionJugador;
import com.arimar.gwent.mcp.bff.dto.Dto.JugarCarta;
import com.arimar.gwent.mcp.bff.dto.Dto.Mulligan;
import com.arimar.gwent.mcp.bff.dto.Dto.Partida;
import com.arimar.gwent.mcp.bff.dto.Dto.Solicitud;
import com.arimar.gwent.mcp.bff.dto.Dto.UsarLider;
import com.arimar.gwent.mcp.juego.JugadasValidas;
import com.arimar.gwent.mcp.texto.Formato;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * La partida: ver la mesa, mulligan, jugar cartas, usar el líder, pasar, abandonar y esperar el turno.
 *
 * <p>Las acciones van sobre la partida en curso del jugador (solo puede haber una a la vez), así Claude no tiene que
 * pasar el id. Cada acción devuelve la mesa actualizada con las jugadas siguientes: una llamada por jugada.
 */
@Component
public class PartidaTools {

    private static final ParameterizedTypeReference<Partida> PARTIDA = new ParameterizedTypeReference<>() { };
    private static final int ESPERA_POR_DEFECTO = 50;
    private static final int ESPERA_MAXIMA = 120;

    private final BffClient bff;
    private final SesionJugador sesion;
    private final Apodos apodos;
    private final Duration intervalo;
    /**
     * Última partida que se mostró en esta sesión. Cuando una partida termina, /activa deja de devolverla: sin esto, el
     * jugador que no hizo la última jugada recibiría "no tenés partida" y nunca vería el resultado.
     */
    private volatile Long ultimaPartidaId;

    public PartidaTools(BffClient bff, SesionJugador sesion, Apodos apodos,
                        @Value("${gwent.esperar-turno.intervalo:2s}") Duration intervalo) {
        this.bff = bff;
        this.sesion = sesion;
        this.apodos = apodos;
        this.intervalo = intervalo;
    }

    @McpTool(name = "ver_partida",
            description = "El estado de una partida: de quién es el turno, vidas, fuerza, las tres filas de cada lado, el clima, "
                    + "tu mano (con el id de cada carta, que es el que se usa para jugarla), los cementerios, las rondas jugadas "
                    + "y, al final, qué podés hacer ahora con los parámetros exactos. Sin partidaId muestra la partida en curso.",
            annotations = @McpTool.McpAnnotations(title = "Ver partida", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String verPartida(
            @McpToolParam(description = "Opcional: id de una partida (también terminada). Sin él, la partida en curso.", required = false) Long partidaId) {
        return Trazabilidad.ejecutar("ver_partida", () -> {
            if (partidaId != null) return mesa(bff.get("/api/v1/partidas/" + partidaId, PARTIDA));
            Partida p = activaOUltima();
            if (p == null) return sinPartida();
            return "TERMINADA".equals(p.estado())
                    ? "No tenés ninguna partida en curso. La última que jugaste terminó así:\n\n" + mesa(p)
                    : mesa(p);
        });
    }

    @McpTool(name = "esperar_turno",
            description = "Espera a que te toque jugar (o a que termine la partida) y devuelve la mesa. Usala en vez de llamar "
                    + "ver_partida una y otra vez mientras juega el rival. Si enviaste un desafío y todavía no hay partida, "
                    + "espera a que lo acepten. Si se cumple el tiempo y todavía no te toca, lo dice: volvé a llamarla.",
            annotations = @McpTool.McpAnnotations(title = "Esperar turno", readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public String esperarTurno(
            @McpToolParam(description = "Segundos máximos de espera (5 a 120, por defecto 50).", required = false) Integer segundos) {
        long limite = System.nanoTime() + Duration.ofSeconds(segundos == null ? ESPERA_POR_DEFECTO : Math.max(5, Math.min(ESPERA_MAXIMA, segundos))).toNanos();
        return Trazabilidad.ejecutar("esperar_turno", () -> {
            Partida p = activa();
            if (p == null) {
                // Sin partida en curso: si hay un desafío enviado pendiente, se espera a que lo acepten (antes respondía
                // "no tenés partida" al instante y Claude la llamaba una y otra vez). Tiene prioridad sobre mostrar la
                // última partida terminada de la sesión.
                List<Solicitud> enviados = enviadosPendientes();
                if (enviados.isEmpty()) {
                    Partida ultima = ultimaVista();
                    return ultima == null ? sinPartida() : mesa(ultima);
                }
                while (p == null) {
                    if (System.nanoTime() >= limite) {
                        return "Todavía no aceptaron tu desafío a " + apodos.de(enviados.get(0).jugadorOponenteId())
                                + " [id " + enviados.get(0).id() + "]. Volvé a llamar esperar_turno para seguir esperando.";
                    }
                    dormir();
                    p = activa();
                    if (p == null && enviadosPendientes().isEmpty()) {
                        return "Tu desafío ya no está pendiente: lo rechazaron o se canceló (mirá ver_desafios).";
                    }
                }
            }
            // Desde acá se consulta por id: si la partida termina mientras se espera, /activa ya no la devolvería.
            while (!JugadasValidas.leToca(p) && System.nanoTime() < limite) {
                dormir();
                p = bff.get("/api/v1/partidas/" + p.id(), PARTIDA);
            }
            if (!JugadasValidas.leToca(p)) {
                return "Todavía no te toca (" + Formato.situacion(p, apodos.de(p.oponente().jugadorId()))
                        + "). Volvé a llamar esperar_turno.";
            }
            return mesa(p);
        });
    }

    @McpTool(name = "mulligan",
            description = "Al empezar la partida, cambia hasta 2 cartas de tu mano por otras del mazo (una sola vez). "
                    + "Con cartaIds vacío te quedás con la mano como está.",
            annotations = @McpTool.McpAnnotations(title = "Mulligan", readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public String mulligan(
            @McpToolParam(description = "Ids de las cartas de tu mano a cambiar (0 a 2).", required = true) List<Long> cartaIds) {
        List<Long> ids = cartaIds == null ? List.of() : cartaIds.stream().distinct().toList();
        if (ids.size() > 2) throw new IllegalArgumentException("En el mulligan se cambian como máximo 2 cartas.");
        return accion("mulligan", p -> {
            if (!JugadasValidas.debeHacerMulligan(p)) {
                throw new IllegalArgumentException("No hay mulligan pendiente: " + Formato.situacion(p, apodos.de(p.oponente().jugadorId())) + ".");
            }
            return bff.post("/api/v1/partidas/" + p.id() + "/mulligan", new Mulligan(ids), PARTIDA);
        });
    }

    @McpTool(name = "jugar_carta",
            description = "Juega una carta de tu mano. Los parámetros que necesita cada carta están en \"Qué podés hacer\" de "
                    + "ver_partida: fila para unidades ágiles y para el cuerno o el hongo de la furia; objetivoId para el señuelo; "
                    + "reviveId (opcional) para un médico, y reviveFila si la unidad que revive es ágil.",
            annotations = @McpTool.McpAnnotations(title = "Jugar carta", readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public String jugarCarta(
            @McpToolParam(description = "Id de la carta en tu mano (el [id N] de ver_partida).", required = true) Long cartaId,
            @McpToolParam(description = "CUERPO_A_CUERPO, DISTANCIA o ASEDIO, cuando la carta lo pide.", required = false) String fila,
            @McpToolParam(description = "Señuelo: id de la unidad tuya del campo que vuelve a tu mano.", required = false) Long objetivoId,
            @McpToolParam(description = "Médico: id de la unidad de tu cementerio a revivir.", required = false) Long reviveId,
            @McpToolParam(description = "Médico: fila de la unidad revivida, solo si es ágil.", required = false) String reviveFila) {
        return accion("jugar_carta", p -> {
            JugarCarta pedido = JugadasValidas.jugarCarta(p, cartaId, fila, objetivoId, reviveId, reviveFila);
            return bff.post("/api/v1/partidas/" + p.id() + "/jugar-carta", pedido, PARTIDA);
        });
    }

    @McpTool(name = "usar_lider",
            description = "Usa la habilidad de tu líder (una vez por partida, en tu turno). Algunos líderes piden objetivoId "
                    + "(una carta de un cementerio) o descartarIds (2 cartas de tu mano): lo indica \"Qué podés hacer\" de ver_partida.",
            annotations = @McpTool.McpAnnotations(title = "Usar líder", readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public String usarLider(
            @McpToolParam(description = "Id de la carta del cementerio, si el líder lo pide.", required = false) Long objetivoId,
            @McpToolParam(description = "Ids de 2 cartas de tu mano a descartar, si el líder lo pide.", required = false) List<Long> descartarIds) {
        return accion("usar_lider", p -> {
            UsarLider pedido = JugadasValidas.usarLider(p, objetivoId, descartarIds);
            return bff.post("/api/v1/partidas/" + p.id() + "/usar-lider", pedido, PARTIDA);
        });
    }

    @McpTool(name = "pasar_ronda",
            description = "Pasás: no jugás más cartas en esta ronda. Cuando pasan los dos, gana la ronda quien tenga más fuerza "
                    + "y el que pierde pierde una vida. Las cartas que no jugaste quedan en tu mano para las rondas siguientes.",
            annotations = @McpTool.McpAnnotations(title = "Pasar ronda", readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public String pasarRonda() {
        return accion("pasar_ronda", p -> {
            if (!JugadasValidas.puedeActuar(p)) {
                throw new IllegalArgumentException("Ahora no podés pasar: " + Formato.situacion(p, apodos.de(p.oponente().jugadorId())) + ".");
            }
            return bff.post("/api/v1/partidas/" + p.id() + "/pasar", null, PARTIDA);
        });
    }

    @McpTool(name = "abandonar_partida",
            description = "Abandona la partida en curso: la perdés y gana el rival. No se puede deshacer: confirmá con el usuario antes de usarla.",
            annotations = @McpTool.McpAnnotations(title = "Abandonar partida", readOnlyHint = false, destructiveHint = true, idempotentHint = false, openWorldHint = false))
    public String abandonarPartida() {
        return accion("abandonar_partida", p -> bff.post("/api/v1/partidas/" + p.id() + "/abandonar", null, PARTIDA));
    }

    // ==================== Auxiliares ====================

    /** Busca la partida en curso, ejecuta la acción y devuelve la mesa como quedó. */
    private String accion(String tool, java.util.function.Function<Partida, Partida> hacer) {
        return Trazabilidad.ejecutar(tool, () -> {
            Partida actual = activaOUltima();
            if (actual == null) throw new IllegalArgumentException(sinPartida());
            if ("TERMINADA".equals(actual.estado())) {
                throw new IllegalArgumentException("La partida " + actual.id() + " ya terminó ("
                        + Formato.situacion(actual, apodos.de(actual.oponente().jugadorId())) + "). " + sinPartida());
            }
            return mesa(hacer.apply(actual));
        });
    }

    /**
     * La partida en curso; si no hay, la última que se vio en esta sesión (puede haber terminado mientras jugaba el
     * rival); null si no hay ninguna.
     */
    private Partida activaOUltima() {
        Partida p = activa();
        return p != null ? p : ultimaVista();
    }

    /** La partida en curso, o null si no hay (404). */
    private Partida activa() {
        try {
            return bff.get("/api/v1/partidas/activa", PARTIDA);
        } catch (BffException e) {
            if (e.status() != 404) throw e;
            return null;
        }
    }

    /** La última partida que se mostró en esta sesión, o null. */
    private Partida ultimaVista() {
        Long ultima = ultimaPartidaId;
        return ultima == null ? null : bff.get("/api/v1/partidas/" + ultima, PARTIDA);
    }

    /** Desafíos enviados por el jugador que siguen pendientes. */
    private List<Solicitud> enviadosPendientes() {
        return bff.get("/api/v1/solicitudes/enviadas", new ParameterizedTypeReference<List<Solicitud>>() { }).stream()
                .filter(s -> "PENDIENTE".equals(s.estado()))
                .toList();
    }

    private String mesa(Partida p) {
        ultimaPartidaId = p.id();
        return Formato.partida(p, sesion.jugador().gameIdTag(), apodos.de(p.oponente().jugadorId()));
    }

    private static String sinPartida() {
        return "No tenés ninguna partida en curso. Una partida empieza cuando alguien acepta un desafío tuyo "
                + "o vos aceptás uno (ver_desafios).";
    }

    private void dormir() {
        try {
            Thread.sleep(intervalo.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La espera se interrumpió.");
        }
    }
}
