package com.arimar.gwent.mcp.juego;

import com.arimar.gwent.mcp.bff.dto.Dto.CartaPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.JugadorPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.JugarCarta;
import com.arimar.gwent.mcp.bff.dto.Dto.Partida;
import com.arimar.gwent.mcp.bff.dto.Dto.Tablero;
import com.arimar.gwent.mcp.bff.dto.Dto.UsarLider;
import com.arimar.gwent.mcp.texto.Textos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Qué puede hacer el jugador en este momento de la partida, y con qué parámetros. Es la misma lógica que usa el
 * frontend para habilitar cada carta ({@code frontend/src/pages/PartidaPage.tsx}), escrita en Java.
 *
 * <p>Tiene dos usos:
 * <ul>
 *   <li>{@link #describir}: la lista de jugadas posibles que ve Claude al final de {@code ver_partida}, ya con los
 *       parámetros exactos (fila, objetivo, a quién revivir). Así no tiene que adivinarlos.</li>
 *   <li>{@link #jugarCarta} y {@link #usarLider}: validan lo que manda Claude antes de llamar al BFF y completan lo
 *       que se deduce solo (la fila de una unidad no ágil). Si algo no cuadra, el error explica las opciones válidas.</li>
 * </ul>
 * El backend sigue siendo quien decide: esto solo evita viajes inútiles y da mejores mensajes. Clase pura, sin Spring.
 */
public final class JugadasValidas {

    private JugadasValidas() {
    }

    private static final List<String> FILAS_AGIL = List.of("CUERPO_A_CUERPO", "DISTANCIA");

    // ==================== Estado ====================

    /** El jugador puede jugar una carta, usar el líder o pasar. */
    public static boolean puedeActuar(Partida p) {
        return "EN_CURSO".equals(p.estado()) && p.esMiTurno() && !p.yo().paso();
    }

    /** Tiene que elegir las cartas del mulligan. */
    public static boolean debeHacerMulligan(Partida p) {
        return "MULLIGAN".equals(p.estado()) && !p.yo().mulliganCompleto();
    }

    /** Ya no hay nada que esperar: le toca, tiene que hacer el mulligan o la partida terminó. */
    public static boolean leToca(Partida p) {
        return puedeActuar(p) || debeHacerMulligan(p) || "TERMINADA".equals(p.estado());
    }

    // ==================== Descripción para Claude ====================

    /** Las jugadas posibles, una por línea, con la tool y los parámetros a usar. */
    public static String describir(Partida p) {
        if ("TERMINADA".equals(p.estado())) return "";
        if (debeHacerMulligan(p)) {
            return "Qué podés hacer:\n  mulligan cartaIds=[hasta 2 ids de tu mano] — cambia esas cartas por otras del mazo; "
                    + "cartaIds=[] para quedarte con esta mano.";
        }
        if (!puedeActuar(p)) {
            return "Ahora no podés jugar: usá esperar_turno para esperar a que te toque.";
        }
        List<String> lineas = new ArrayList<>();
        List<String> noJugables = new ArrayList<>();
        for (CartaPartida c : p.yo().mano()) {
            opcionCarta(p, c).ifPresentOrElse(lineas::add, () -> noJugables.add(c.nombre() + " [id " + c.id() + "]: " + motivoNoJugable(p, c)));
        }
        opcionLider(p).ifPresent(lineas::add);
        lineas.add("pasar_ronda — no jugás más cartas en esta ronda (" + (p.oponente().paso()
                ? "el rival ya pasó: la ronda se cierra y gana quien tenga más fuerza"
                : "el rival puede seguir jugando") + ").");

        StringBuilder sb = new StringBuilder("Qué podés hacer (te toca):\n");
        lineas.forEach(l -> sb.append("  ").append(l).append('\n'));
        if (!noJugables.isEmpty()) {
            sb.append("No se pueden jugar ahora: ").append(String.join("; ", noJugables)).append('\n');
        }
        return sb.toString().stripTrailing();
    }

    private static Optional<String> opcionCarta(Partida p, CartaPartida c) {
        String base = "jugar_carta cartaId=" + c.id();
        String nombre = c.nombre();
        switch (c.tipo()) {
            case "CLIMA":
                return Optional.of(base + " — " + nombre + " (clima: afecta a los dos jugadores)");
            case "ESPECIAL":
                switch (c.habilidad()) {
                    case "DECOY": {
                        List<CartaPartida> objetivos = objetivosSenuelo(p.yo());
                        if (objetivos.isEmpty()) return Optional.empty();
                        return Optional.of(base + " objetivoId=" + ids(objetivos) + " — " + nombre + " (devuelve a tu mano una de: "
                                + nombres(objetivos) + ")");
                    }
                    case "CUERNO_DEL_COMANDANTE", "MARDROEME": {
                        List<String> filas = filasLateralLibre(p.yo().tablero());
                        if (filas.isEmpty()) return Optional.empty();
                        return Optional.of(base + " fila=" + String.join("|", filas) + " — " + nombre + " (" + Textos.habilidad(c.habilidad()) + ")");
                    }
                    case "CLIMA_LIMPIO", "SCORCH":
                        return Optional.of(base + " — " + nombre + " (" + Textos.habilidad(c.habilidad()) + ")");
                    default:
                        return Optional.empty();
                }
            case "UNIDAD": {
                String fila = "AGIL".equals(c.fila()) ? " fila=CUERPO_A_CUERPO|DISTANCIA" : "";
                String donde = "AGIL".equals(c.fila()) ? "ágil: elegí la fila" : "va a " + Textos.fila(c.fila());
                if ("ESPIA".equals(c.habilidad())) donde += ", al campo del rival; robás 2";
                String extra = "";
                if ("MEDICO".equals(c.habilidad())) {
                    List<CartaPartida> revivibles = revivibles(p.yo());
                    extra = revivibles.isEmpty() ? " (médico: no hay a quién revivir)"
                            : " [opcional reviveId=" + ids(revivibles) + "] (médico: revive una de " + nombres(revivibles) + ")";
                }
                return Optional.of(base + fila + extra + " — " + nombre + " " + c.fuerza() + " (" + donde + ")");
            }
            default:
                return Optional.empty();
        }
    }

    private static String motivoNoJugable(Partida p, CartaPartida c) {
        if ("DECOY".equals(c.habilidad())) return "no tenés unidades no héroe en el campo para devolver";
        if ("CUERNO_DEL_COMANDANTE".equals(c.habilidad()) || "MARDROEME".equals(c.habilidad())) {
            return "las tres filas ya tienen ocupado el espacio lateral";
        }
        return "esta carta no se puede jugar (" + Textos.habilidad(c.habilidad()) + ")";
    }

    private static Optional<String> opcionLider(Partida p) {
        CartaPartida lider = p.yo().lider();
        if (lider == null || p.yo().liderUsado() || Textos.LIDER_AUTOMATICO.contains(lider.habilidad())) {
            return Optional.empty();
        }
        String desc = lider.nombre() + " (" + Textos.habilidad(lider.habilidad()) + "; una vez por partida)";
        return switch (lider.habilidad()) {
            case "LIDER_STEAL_GRAVEYARD" -> p.oponente().cementerio().isEmpty() ? Optional.empty()
                    : Optional.of("usar_lider objetivoId=" + ids(p.oponente().cementerio()) + " — " + desc);
            case "LIDER_RESTORE_GRAVEYARD" -> p.yo().cementerio().isEmpty() ? Optional.empty()
                    : Optional.of("usar_lider objetivoId=" + ids(p.yo().cementerio()) + " — " + desc);
            case "LIDER_DISCARD_DRAW" -> p.yo().mano().size() < 2 ? Optional.empty()
                    : Optional.of("usar_lider descartarIds=[2 ids de tu mano] — " + desc);
            default -> Optional.of("usar_lider — " + desc);
        };
    }

    // ==================== Validación de lo que manda Claude ====================

    /**
     * Arma el pedido de jugar_carta a partir de lo que mandó Claude, completando lo que se deduce.
     *
     * @throws IllegalArgumentException si no es su turno o los parámetros no cuadran, con las opciones válidas
     */
    public static JugarCarta jugarCarta(Partida p, long cartaId, String fila, Long objetivoId, Long reviveId, String reviveFila) {
        exigirTurno(p);
        CartaPartida c = p.yo().mano().stream().filter(x -> x.id() == cartaId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("La carta " + cartaId + " no está en tu mano. Tu mano: "
                        + p.yo().mano().stream().map(x -> x.nombre() + " [id " + x.id() + "]").collect(Collectors.joining(", ")) + "."));
        String filaNorm = Textos.normalizar(fila, Textos.FILAS_CAMPO, "Fila");

        return switch (c.tipo()) {
            case "CLIMA" -> new JugarCarta(cartaId, null, null, null, null);
            case "ESPECIAL" -> switch (c.habilidad()) {
                case "DECOY" -> {
                    List<CartaPartida> objetivos = objetivosSenuelo(p.yo());
                    if (objetivos.isEmpty()) throw new IllegalArgumentException("El señuelo necesita una unidad tuya no héroe en el campo, y no tenés ninguna.");
                    if (objetivoId == null || objetivos.stream().noneMatch(o -> o.id() == objetivoId)) {
                        throw new IllegalArgumentException("El señuelo necesita objetivoId: una de tus unidades no héroe del campo: " + nombres(objetivos) + ".");
                    }
                    yield new JugarCarta(cartaId, null, null, null, objetivoId);
                }
                case "CUERNO_DEL_COMANDANTE", "MARDROEME" -> {
                    List<String> libres = filasLateralLibre(p.yo().tablero());
                    if (libres.isEmpty()) throw new IllegalArgumentException("Las tres filas ya tienen ocupado el espacio lateral.");
                    String elegida = filaNorm != null ? filaNorm : libres.size() == 1 ? libres.get(0) : null;
                    if (elegida == null || !libres.contains(elegida)) {
                        throw new IllegalArgumentException(c.nombre() + " necesita fila, una con el espacio lateral libre: " + String.join(", ", libres) + ".");
                    }
                    yield new JugarCarta(cartaId, elegida, null, null, null);
                }
                case "CLIMA_LIMPIO", "SCORCH" -> new JugarCarta(cartaId, null, null, null, null);
                default -> throw new IllegalArgumentException(c.nombre() + " no se puede jugar (" + Textos.habilidad(c.habilidad()) + ").");
            };
            case "UNIDAD" -> {
                String filaUnidad = filaDeUnidad(c, filaNorm, "fila");
                Long revive = null;
                String filaRevive = null;
                if (reviveId != null) {
                    if (!"MEDICO".equals(c.habilidad())) {
                        throw new IllegalArgumentException(c.nombre() + " no es médico: no revive cartas (sacá reviveId).");
                    }
                    CartaPartida r = revivibles(p.yo()).stream().filter(x -> x.id() == reviveId).findFirst()
                            .orElseThrow(() -> new IllegalArgumentException("No se puede revivir " + reviveId
                                    + ". Se puede revivir una unidad no héroe de tu cementerio: " + nombres(revivibles(p.yo())) + "."));
                    revive = r.id();
                    filaRevive = filaDeUnidad(r, Textos.normalizar(reviveFila, Textos.FILAS_CAMPO, "Fila"), "reviveFila");
                }
                yield new JugarCarta(cartaId, filaUnidad, revive, filaRevive, null);
            }
            default -> throw new IllegalArgumentException(c.nombre() + " no se puede jugar.");
        };
    }

    /** Arma el pedido de usar_lider, validando el objetivo o los descartes según la habilidad del líder. */
    public static UsarLider usarLider(Partida p, Long objetivoId, List<Long> descartarIds) {
        exigirTurno(p);
        CartaPartida lider = p.yo().lider();
        if (lider == null) throw new IllegalArgumentException("Tu mazo no tiene líder.");
        if (Textos.LIDER_AUTOMATICO.contains(lider.habilidad())) {
            throw new IllegalArgumentException("Tu líder (" + lider.nombre() + ") es automático: se aplica solo, no se usa.");
        }
        if (p.yo().liderUsado()) throw new IllegalArgumentException("Ya usaste tu líder en esta partida (o un líder rival lo anuló).");
        return switch (lider.habilidad()) {
            case "LIDER_STEAL_GRAVEYARD" -> new UsarLider(objetivoDe(p.oponente().cementerio(), objetivoId, "del cementerio rival"), null);
            case "LIDER_RESTORE_GRAVEYARD" -> new UsarLider(objetivoDe(p.yo().cementerio(), objetivoId, "de tu cementerio"), null);
            case "LIDER_DISCARD_DRAW" -> {
                List<Long> ids = descartarIds == null ? List.of() : descartarIds.stream().distinct().toList();
                List<Long> enMano = p.yo().mano().stream().map(CartaPartida::id).toList();
                if (ids.size() != 2 || !enMano.containsAll(ids)) {
                    throw new IllegalArgumentException("Este líder necesita descartarIds con exactamente 2 cartas distintas de tu mano.");
                }
                yield new UsarLider(null, ids);
            }
            default -> new UsarLider(null, null);
        };
    }

    // ==================== Auxiliares ====================

    private static void exigirTurno(Partida p) {
        if ("TERMINADA".equals(p.estado())) throw new IllegalArgumentException("La partida ya terminó.");
        if (debeHacerMulligan(p)) throw new IllegalArgumentException("Primero tenés que hacer el mulligan (cartaIds=[] para quedarte con tu mano).");
        if ("MULLIGAN".equals(p.estado())) throw new IllegalArgumentException("El rival todavía está haciendo el mulligan: usá esperar_turno.");
        if (p.yo().paso()) throw new IllegalArgumentException("Ya pasaste esta ronda: esperá a que termine (esperar_turno).");
        if (!p.esMiTurno()) throw new IllegalArgumentException("No es tu turno: usá esperar_turno.");
    }

    /** La fila de una unidad: la de la carta, o la elegida si es ágil. */
    private static String filaDeUnidad(CartaPartida c, String elegida, String parametro) {
        if (!"AGIL".equals(c.fila())) return c.fila();
        if (elegida == null || !FILAS_AGIL.contains(elegida)) {
            throw new IllegalArgumentException(c.nombre() + " es ágil: indicá " + parametro + " = CUERPO_A_CUERPO o DISTANCIA.");
        }
        return elegida;
    }

    private static long objetivoDe(List<CartaPartida> cementerio, Long objetivoId, String deDonde) {
        if (cementerio.isEmpty()) throw new IllegalArgumentException("No hay cartas " + deDonde + ".");
        if (objetivoId == null || cementerio.stream().noneMatch(c -> c.id() == objetivoId)) {
            throw new IllegalArgumentException("Este líder necesita objetivoId, una carta " + deDonde + ": " + nombres(cementerio) + ".");
        }
        return objetivoId;
    }

    /** Unidades propias no héroe en el campo: los objetivos posibles del señuelo. */
    static List<CartaPartida> objetivosSenuelo(JugadorPartida yo) {
        Tablero t = yo.tablero();
        return Stream.of(t.cuerpoACuerpo(), t.distancia(), t.asedio()).flatMap(List::stream)
                .filter(c -> "UNIDAD".equals(c.tipo()) && !c.esHeroe()).toList();
    }

    /** Unidades no héroe del cementerio propio: las que puede revivir un médico. */
    static List<CartaPartida> revivibles(JugadorPartida yo) {
        return yo.cementerio().stream().filter(c -> "UNIDAD".equals(c.tipo()) && !c.esHeroe()).toList();
    }

    /** Filas propias con el espacio lateral libre (para el cuerno y el hongo de la furia). */
    static List<String> filasLateralLibre(Tablero t) {
        Map<String, CartaPartida> lateral = new java.util.LinkedHashMap<>();
        lateral.put("CUERPO_A_CUERPO", t.slotLateralCuerpoACuerpo());
        lateral.put("DISTANCIA", t.slotLateralDistancia());
        lateral.put("ASEDIO", t.slotLateralAsedio());
        return lateral.entrySet().stream().filter(e -> e.getValue() == null).map(Map.Entry::getKey).toList();
    }

    private static String ids(List<CartaPartida> cartas) {
        return cartas.stream().map(c -> String.valueOf(c.id())).collect(Collectors.joining("|"));
    }

    private static String nombres(List<CartaPartida> cartas) {
        return cartas.stream().map(c -> c.nombre() + " [id " + c.id() + "]").collect(Collectors.joining(", "));
    }
}
