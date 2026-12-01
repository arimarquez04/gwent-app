package com.arimar.gwent.mcp.texto;

import com.arimar.gwent.mcp.bff.dto.Dto.Carta;
import com.arimar.gwent.mcp.bff.dto.Dto.CartaJugador;
import com.arimar.gwent.mcp.bff.dto.Dto.CartaPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.JugadorPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.Mazo;
import com.arimar.gwent.mcp.bff.dto.Dto.MazoCarta;
import com.arimar.gwent.mcp.bff.dto.Dto.Partida;
import com.arimar.gwent.mcp.bff.dto.Dto.Perfil;
import com.arimar.gwent.mcp.bff.dto.Dto.RankingEntry;
import com.arimar.gwent.mcp.bff.dto.Dto.Ronda;
import com.arimar.gwent.mcp.bff.dto.Dto.Solicitud;
import com.arimar.gwent.mcp.bff.dto.Dto.Tablero;
import com.arimar.gwent.mcp.juego.JugadasValidas;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Convierte lo que devuelve el BFF en texto para Claude. Es lo que lee el modelo para decidir, así que:
 * <ul>
 *   <li>siempre muestra los ids que necesita para la próxima acción, con una forma fija: {@code [id 812]};</li>
 *   <li>explica las habilidades en castellano, en vez del nombre del enum;</li>
 *   <li>no repite datos que no sirven para decidir (fechas, urls de imagen).</li>
 * </ul>
 * Clase sin estado ni dependencias: se testea con datos armados a mano.
 */
public final class Formato {

    private Formato() {
    }

    // ==================== Cuenta ====================

    public static String perfil(Perfil p, String gameIdTag, RankingEntry ranking) {
        int jugadas = p.victorias() + p.derrotas() + p.empates();
        StringBuilder sb = new StringBuilder();
        sb.append("Jugador: ").append(p.apodo()).append(" (").append(gameIdTag).append("), nivel ").append(p.nivel()).append('\n');
        sb.append("Partidas: ").append(jugadas).append(" (").append(p.victorias()).append(" victorias, ")
                .append(p.derrotas()).append(" derrotas, ").append(p.empates()).append(" empates)");
        if (jugadas > 0) {
            sb.append(", ").append(Math.round(100.0 * p.victorias() / jugadas)).append("% ganadas");
        }
        sb.append('\n');
        sb.append(ranking != null ? "Puesto en el ranking: " + ranking.posicion() : "Todavía no figura en el ranking.");
        return sb.toString();
    }

    public static String ranking(List<RankingEntry> filas, String miId) {
        if (filas.isEmpty()) return "El ranking está vacío.";
        StringBuilder sb = new StringBuilder("Ranking (").append(filas.size()).append(" jugadores). Para desafiar a alguien se usa su jugadorId.\n");
        for (RankingEntry r : filas) {
            sb.append(String.format("%3d. %s — %dV %dD %dE (%d partidas)  jugadorId %s%s%n", r.posicion(), r.apodo(),
                    r.victorias(), r.derrotas(), r.empates(), r.totalPartidas(), r.jugadorId(),
                    r.jugadorId().equals(miId) ? "  ← vos" : ""));
        }
        return sb.toString().stripTrailing();
    }

    // ==================== Cartas ====================

    /** Una carta en una línea: [id 5] Nombre — unidad de asedio, fuerza 7, héroe. Habilidad. */
    public static String carta(Carta c) {
        return "[id " + c.id() + "] " + c.nombre() + " — " + descripcion(c.tipo(), c.fila(), c.fuerza(), c.esHeroe(), c.habilidad());
    }

    private static String descripcion(String tipo, String fila, Integer fuerza, boolean heroe, String habilidad) {
        StringBuilder sb = new StringBuilder();
        switch (tipo) {
            case "UNIDAD" -> sb.append("AGIL".equals(fila) ? "unidad ágil (cuerpo a cuerpo o distancia)" : "unidad de " + Textos.fila(fila))
                    .append(", fuerza ").append(fuerza);
            case "CLIMA" -> sb.append("clima").append(fila != null ? " en " + Textos.fila(fila) : "");
            case "ESPECIAL" -> sb.append("especial");
            case "LIDER" -> sb.append(Textos.LIDER_AUTOMATICO.contains(habilidad) ? "líder automático" : "líder");
            default -> sb.append(tipo.toLowerCase());
        }
        if (heroe && !"LIDER".equals(tipo)) sb.append(", héroe (inmune a efectos)");
        String h = Textos.habilidad(habilidad);
        if (!h.isEmpty()) sb.append("LIDER".equals(tipo) ? ": " : ". ").append(h);
        return sb.toString();
    }

    public static String coleccion(List<CartaJugador> cartas, String filtro) {
        if (cartas.isEmpty()) return "No hay cartas en tu colección" + filtro + ".";
        int copias = cartas.stream().mapToInt(CartaJugador::cantidad).sum();
        StringBuilder sb = new StringBuilder("Tu colección" + filtro + ": " + cartas.size() + " cartas distintas, " + copias + " copias.\n");
        porFaccion(cartas, cj -> cj.carta().faccion()).forEach((faccion, lista) -> {
            sb.append('\n').append(Textos.faccion(faccion)).append(":\n");
            lista.stream().sorted(Comparator.comparing((CartaJugador cj) -> orden(cj.carta().tipo())).thenComparing(cj -> -nvl(cj.carta().fuerza())))
                    .forEach(cj -> sb.append("  ").append(carta(cj.carta()))
                            .append("  (tenés ").append(cj.cantidad()).append(" de ").append(cj.carta().maxCopias()).append(")\n"));
        });
        return sb.toString().stripTrailing();
    }

    /** @param copias copias que tiene el jugador de cada carta (id de catálogo → cantidad) */
    public static String catalogo(List<Carta> cartas, Map<Long, Integer> copias, String filtro) {
        if (cartas.isEmpty()) return "No hay cartas en el catálogo" + filtro + ".";
        StringBuilder sb = new StringBuilder("Catálogo" + filtro + ": " + cartas.size() + " cartas. "
                + "\"tenés 0\" = sin desbloquear (se desbloquea una copia por vez).\n");
        porFaccion(cartas, Carta::faccion).forEach((faccion, lista) -> {
            sb.append('\n').append(Textos.faccion(faccion)).append(":\n");
            lista.stream().sorted(Comparator.comparing((Carta c) -> orden(c.tipo())).thenComparing(c -> -nvl(c.fuerza())))
                    .forEach(c -> sb.append("  ").append(carta(c)).append("  (tenés ").append(copias.getOrDefault(c.id(), 0))
                            .append(" de ").append(c.maxCopias()).append(")\n"));
        });
        return sb.toString().stripTrailing();
    }

    // ==================== Mazos ====================

    public static String mazos(List<Mazo> mazos) {
        if (mazos.isEmpty()) return "No tenés mazos. Se pueden tener hasta 3 por facción.";
        StringBuilder sb = new StringBuilder("Tus mazos (para desafiar o aceptar hace falta uno ACTIVO, con al menos "
                + Textos.MIN_UNIDADES + " unidades; uno activo por facción):\n");
        for (Mazo m : mazos) {
            sb.append(String.format("  [id %d] %s — %s, %s, líder %s, %d unidades%s%n", m.id(), m.nombre(), Textos.faccion(m.faccion()),
                    m.estado(), m.lider() != null ? m.lider().nombre() : "ninguno", m.totalUnidades(),
                    m.totalUnidades() < Textos.MIN_UNIDADES ? " (faltan " + (Textos.MIN_UNIDADES - m.totalUnidades()) + " para activarlo)" : ""));
        }
        return sb.toString().stripTrailing();
    }

    public static String mazo(Mazo m) {
        int total = m.cartas().stream().mapToInt(MazoCarta::cantidad).sum();
        StringBuilder sb = new StringBuilder();
        sb.append("Mazo [id ").append(m.id()).append("] ").append(m.nombre()).append(" — ").append(Textos.faccion(m.faccion()))
                .append(", ").append(m.estado()).append('\n');
        sb.append("Líder: ").append(m.lider() != null ? carta(m.lider()) : "ninguno (se puede jugar, sin habilidad de líder)").append('\n');
        sb.append("Unidades: ").append(m.totalUnidades()).append(" de ").append(Textos.MIN_UNIDADES).append(" mínimas")
                .append(m.totalUnidades() >= Textos.MIN_UNIDADES ? " (alcanza para activarlo)" : " (faltan " + (Textos.MIN_UNIDADES - m.totalUnidades()) + ")")
                .append(". Total: ").append(total).append(" cartas.\n");
        m.cartas().stream().sorted(Comparator.comparing((MazoCarta mc) -> orden(mc.carta().tipo())).thenComparing(mc -> -nvl(mc.carta().fuerza())))
                .forEach(mc -> sb.append("  ").append(mc.cantidad()).append("× ").append(carta(mc.carta())).append('\n'));
        return sb.toString().stripTrailing();
    }

    // ==================== Desafíos ====================

    /**
     * @param apodos apodo de cada jugador por id
     * @param misMazos nombre de cada mazo propio por id (para decir con qué mazo se desafió)
     */
    public static String desafios(List<Solicitud> recibidas, List<Solicitud> enviadas, Map<String, String> apodos, Map<Long, String> misMazos) {
        StringBuilder sb = new StringBuilder();
        sb.append("Desafíos recibidos (pendientes): ").append(recibidas.size()).append('\n');
        for (Solicitud s : recibidas) {
            sb.append("  [id ").append(s.id()).append("] de ").append(apodos.getOrDefault(s.jugadorCreadorId(), "?"))
                    .append(" — se acepta eligiendo uno de tus mazos activos\n");
        }
        sb.append("Desafíos enviados (pendientes): ").append(enviadas.size()).append('\n');
        for (Solicitud s : enviadas) {
            sb.append("  [id ").append(s.id()).append("] a ").append(apodos.getOrDefault(s.jugadorOponenteId(), "?"))
                    .append(" con tu mazo ").append(misMazos.getOrDefault(s.mazoCreadorId(), "id " + s.mazoCreadorId())).append('\n');
        }
        return sb.toString().stripTrailing();
    }

    // ==================== Partida ====================

    /** El estado completo de la mesa, desde el punto de vista del jugador de la sesión. */
    public static String partida(Partida p, String miNombre, String rival) {
        StringBuilder sb = new StringBuilder();
        // En el mulligan el backend informa rondaActual = 0: se omite, la situación ya dice "MULLIGAN".
        sb.append("Partida ").append(p.id()).append(p.rondaActual() > 0 ? " — ronda " + p.rondaActual() : "")
                .append(" — ").append(situacion(p, rival)).append("\n\n");

        sb.append(lado("Vos (" + miNombre + ")", p.yo())).append('\n');
        sb.append(lado("Rival (" + rival + ")", p.oponente())).append('\n');

        if (!p.climaEnCampo().isEmpty()) {
            sb.append("\nClima en el campo (afecta a los dos): ")
                    .append(p.climaEnCampo().stream().map(c -> c.nombre() + (c.fila() != null ? " (" + Textos.fila(c.fila()) + ")" : " (" + Textos.habilidad(c.habilidad()) + ")"))
                            .collect(Collectors.joining(", "))).append('\n');
        }

        sb.append("\nTablero del rival:\n").append(tablero(p.oponente().tablero(), List.of("ASEDIO", "DISTANCIA", "CUERPO_A_CUERPO")));
        sb.append("Tu tablero:\n").append(tablero(p.yo().tablero(), List.of("CUERPO_A_CUERPO", "DISTANCIA", "ASEDIO")));

        if (p.yo().mano() != null) {
            sb.append("\nTu mano (").append(p.yo().mano().size()).append(" cartas; el id es el que se usa para jugarla):\n");
            p.yo().mano().stream().sorted(Comparator.comparing((CartaPartida c) -> orden(c.tipo())).thenComparing(c -> -nvl(c.fuerza())))
                    .forEach(c -> sb.append("  ").append(cartaPartida(c)).append('\n'));
        }
        if (p.oponente().cartasReveladas() != null && !p.oponente().cartasReveladas().isEmpty()) {
            sb.append("\nCartas reveladas de la mano rival: ")
                    .append(p.oponente().cartasReveladas().stream().map(CartaPartida::nombre).collect(Collectors.joining(", "))).append('\n');
        }
        sb.append(cementerio("\nTu cementerio", p.yo().cementerio()));
        sb.append(cementerio("Cementerio rival", p.oponente().cementerio()));

        if (!p.rondas().isEmpty()) {
            sb.append("\nRondas jugadas:\n");
            for (Ronda r : p.rondas()) {
                String quien = r.empate() ? "empate" : r.ganadorId() != null && r.ganadorId().equals(p.yo().jugadorId()) ? "ganaste" : "ganó " + rival;
                sb.append("  Ronda ").append(r.numeroRonda()).append(": ").append(r.miPuntaje()).append(" a ").append(r.puntajeOponente())
                        .append(" — ").append(quien).append('\n');
            }
        }
        // Al final, qué puede hacer ahora y con qué parámetros (JugadasValidas): es lo que Claude usa para decidir.
        String jugadas = JugadasValidas.describir(p);
        if (!jugadas.isEmpty()) sb.append('\n').append(jugadas);
        return sb.toString().stripTrailing();
    }

    /** Qué pasa ahora y qué le toca hacer al jugador. */
    public static String situacion(Partida p, String rival) {
        return switch (p.estado()) {
            case "TERMINADA" -> {
                if (p.abandonadaPor() != null) {
                    yield p.abandonadaPor().equals(p.yo().jugadorId()) ? "TERMINADA: abandonaste (perdiste)" : "TERMINADA: " + rival + " abandonó (ganaste)";
                }
                if (p.empate()) yield "TERMINADA: empate";
                yield p.yo().jugadorId().equals(p.ganadorId()) ? "TERMINADA: ganaste" : "TERMINADA: perdiste";
            }
            case "MULLIGAN" -> p.yo().mulliganCompleto()
                    ? "MULLIGAN: ya elegiste; esperando a " + rival
                    : "MULLIGAN: podés cambiar hasta 2 cartas de tu mano (o ninguna) antes de empezar";
            default -> {
                if (p.yo().paso()) yield "EN CURSO: pasaste esta ronda; " + rival + " sigue jugando hasta pasar";
                if (p.esMiTurno()) yield "EN CURSO: TE TOCA JUGAR" + (p.oponente().paso() ? " (" + rival + " ya pasó: jugá o pasá para cerrar la ronda)" : "");
                yield "EN CURSO: turno de " + rival;
            }
        };
    }

    private static String lado(String quien, JugadorPartida j) {
        String lider = j.lider() == null ? "sin líder"
                : "líder " + j.lider().nombre() + " (" + Textos.habilidad(j.lider().habilidad()) + ")"
                + (Textos.LIDER_AUTOMATICO.contains(j.lider().habilidad()) ? " [automático]" : j.liderUsado() ? " [ya usado]" : " [disponible]");
        return String.format("%s: %d/2 vidas, fuerza %d, %d en mano, %d en mazo, %d en cementerio%s; %s",
                quien, j.vidas(), j.fuerzaTotal(), j.manoCount(), j.mazoCount(), j.cementerio().size(), j.paso() ? ", PASÓ" : "", lider);
    }

    private static String tablero(Tablero t, List<String> orden) {
        StringBuilder sb = new StringBuilder();
        for (String fila : orden) {
            List<CartaPartida> cartas = switch (fila) {
                case "CUERPO_A_CUERPO" -> t.cuerpoACuerpo();
                case "DISTANCIA" -> t.distancia();
                default -> t.asedio();
            };
            int fuerza = switch (fila) {
                case "CUERPO_A_CUERPO" -> t.fuerzaCuerpoACuerpo();
                case "DISTANCIA" -> t.fuerzaDistancia();
                default -> t.fuerzaAsedio();
            };
            CartaPartida lateral = switch (fila) {
                case "CUERPO_A_CUERPO" -> t.slotLateralCuerpoACuerpo();
                case "DISTANCIA" -> t.slotLateralDistancia();
                default -> t.slotLateralAsedio();
            };
            sb.append("  ").append(Textos.fila(fila)).append(" (").append(fuerza).append("): ")
                    .append(cartas.isEmpty() ? "—" : cartas.stream().map(Formato::enCampo).collect(Collectors.joining(", ")));
            if (lateral != null) sb.append("  [lateral: ").append(lateral.nombre()).append(']');
            sb.append('\n');
        }
        return sb.toString();
    }

    /** Carta en el campo: nombre, fuerza base e id (el id sirve como objetivo del señuelo). */
    private static String enCampo(CartaPartida c) {
        Integer fuerza = c.transformado() && c.fuerzaTransformada() != null ? c.fuerzaTransformada() : c.fuerza();
        // Un señuelo jugado queda en la fila de la unidad que devolvió, y no tiene fuerza: sin número (antes decía "null").
        String valor = fuerza != null ? " " + fuerza : " (sin fuerza)";
        return c.nombre() + valor + (c.esHeroe() ? " héroe" : "") + (c.transformado() ? " transformado" : "") + " [id " + c.id() + "]";
    }

    /** Carta de la mano: [id 812] Nombre — unidad ágil, fuerza 5. Habilidad. */
    public static String cartaPartida(CartaPartida c) {
        return "[id " + c.id() + "] " + c.nombre() + " — " + descripcion(c.tipo(), c.fila(), c.fuerza(), c.esHeroe(), c.habilidad());
    }

    private static String cementerio(String titulo, List<CartaPartida> cartas) {
        if (cartas.isEmpty()) return titulo + ": vacío\n";
        return titulo + ": " + cartas.stream().map(c -> c.nombre() + " [id " + c.id() + "]").collect(Collectors.joining(", ")) + '\n';
    }

    // ==================== Auxiliares ====================

    /** Orden de presentación: unidades, especiales, clima, líderes. */
    private static int orden(String tipo) {
        return switch (tipo) {
            case "UNIDAD" -> 0;
            case "ESPECIAL" -> 1;
            case "CLIMA" -> 2;
            default -> 3;
        };
    }

    private static int nvl(Integer n) {
        return n == null ? 0 : n;
    }

    /** Agrupa por facción en el orden de {@link Textos#FACCIONES} (neutrales al final). */
    private static <T> Map<String, List<T>> porFaccion(List<T> items, Function<T, String> faccion) {
        Map<String, List<T>> grupos = items.stream().collect(Collectors.groupingBy(faccion));
        Map<String, List<T>> ordenado = new LinkedHashMap<>();
        Textos.FACCIONES.forEach(f -> { if (grupos.containsKey(f)) ordenado.put(f, grupos.get(f)); });
        grupos.forEach(ordenado::putIfAbsent);
        return ordenado;
    }
}
