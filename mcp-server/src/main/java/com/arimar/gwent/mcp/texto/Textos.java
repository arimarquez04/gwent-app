package com.arimar.gwent.mcp.texto;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Nombres legibles de los enums del backend (facciones, filas, habilidades). Es el equivalente de
 * {@code frontend/src/lib/textos.ts}: si se agrega una habilidad, va en los dos.
 */
public final class Textos {

    private Textos() {
    }

    /** Mínimo de unidades para activar un mazo (gwent.mazos.min-unidades en ingame-service). El backend valida igual. */
    public static final int MIN_UNIDADES = 22;

    public static final List<String> FACCIONES = List.of("REINO_DEL_NORTE", "NILFGAARD", "MONSTRUOS", "SCOIA_TAEL", "SKELLIGE", "NEUTRAL");
    public static final List<String> TIPOS = List.of("UNIDAD", "ESPECIAL", "CLIMA", "LIDER");
    public static final List<String> FILAS_CAMPO = List.of("CUERPO_A_CUERPO", "DISTANCIA", "ASEDIO");

    private static final Map<String, String> FILA = Map.of(
            "CUERPO_A_CUERPO", "cuerpo a cuerpo", "DISTANCIA", "distancia", "ASEDIO", "asedio",
            "AGIL", "ágil");

    private static final Map<String, String> HABILIDAD = Map.ofEntries(
            Map.entry("ESPIA", "Espía: va al campo rival y robás 2 cartas"),
            Map.entry("MEDICO", "Médico: revive una unidad no héroe de tu cementerio"),
            Map.entry("MUSTER", "Reunión: trae al campo sus copias del mazo"),
            Map.entry("DECOY", "Señuelo: devuelve una unidad tuya (no héroe) del campo a la mano"),
            Map.entry("CLIMA_LIMPIO", "Despeja todo el clima"),
            Map.entry("SCORCH", "Quema: destruye las unidades más fuertes del campo (no héroes)"),
            Map.entry("SCORCH_FILA", "Quema la unidad rival más fuerte de su misma fila si esa fila suma 10 o más"),
            Map.entry("BERSERKER", "Berserker: se transforma (más fuerza) con el hongo de la furia en su fila"),
            Map.entry("MARDROEME", "Transforma a los berserkers de la fila (ocupa el espacio lateral)"),
            Map.entry("ENLACE_APRETADO", "Vínculo: su fuerza se multiplica por las copias en la misma fila"),
            Map.entry("VINCULO_ESTRECHO", "Vínculo: su fuerza se multiplica por las copias en la misma fila"),
            Map.entry("REFUERZO_MORAL", "Moral: +1 a las demás unidades de su fila"),
            Map.entry("CUERNO_DEL_COMANDANTE", "Cuerno: duplica la fuerza de las unidades no héroe de una fila"),
            Map.entry("TORMENTA_SKELLIGE", "Clima en distancia y asedio"),
            Map.entry("ESCUDO_IMPENETRABLE", "Escudo (no implementado: no se puede jugar)"),
            Map.entry("LIDER_CLEAR_WEATHER", "despeja todo el clima"),
            Map.entry("LIDER_PICK_FOG", "juega una Niebla espesa de tu mazo"),
            Map.entry("LIDER_PICK_RAIN", "juega una Lluvia acida de tu mazo"),
            Map.entry("LIDER_PICK_FROST", "juega una Tormenta de escarcha de tu mazo"),
            Map.entry("LIDER_STEAL_GRAVEYARD", "llevá a tu mano una carta del cementerio rival"),
            Map.entry("LIDER_RESTORE_GRAVEYARD", "llevá a tu mano una carta de tu cementerio"),
            Map.entry("LIDER_DISCARD_DRAW", "descartá 2 cartas de tu mano y robá 1"),
            Map.entry("LIDER_SCORCH_CAC", "quema la unidad más fuerte del cuerpo a cuerpo rival si suma 10 o más"),
            Map.entry("LIDER_SCORCH_RANGED", "quema la unidad más fuerte de la distancia rival si suma 10 o más"),
            Map.entry("LIDER_REVEAL_HAND", "revela 3 cartas de la mano rival"),
            Map.entry("LIDER_SHUFFLE_GRAVEYARDS", "devuelve los cementerios a los mazos"),
            Map.entry("LIDER_DOUBLE_CAC", "duplica tu cuerpo a cuerpo el resto de la partida"),
            Map.entry("LIDER_DOUBLE_RANGED", "duplica tu distancia el resto de la partida"),
            Map.entry("LIDER_DOUBLE_SIEGE", "duplica tu asedio el resto de la partida"),
            Map.entry("LIDER_DOUBLE_SPIES", "duplica a los espías el resto de la partida"),
            Map.entry("LIDER_HALF_WEATHER", "el clima te reduce a la mitad en vez de a 1"),
            Map.entry("LIDER_CANCEL_LEADER", "anula los líderes de los dos jugadores"),
            Map.entry("LIDER_DRAW_EXTRA", "robás una carta extra al empezar"));

    /** Líderes que se aplican solos: no se pueden usar con la tool de líder (el backend responde 422). */
    public static final Set<String> LIDER_AUTOMATICO = Set.of("LIDER_CANCEL_LEADER", "LIDER_DRAW_EXTRA", "NINGUNA");

    /** "REINO_DEL_NORTE" → "Reino del norte". */
    public static String faccion(String f) {
        if (f == null || f.isBlank()) return "";
        String t = f.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    public static String fila(String f) {
        return f == null ? "" : FILA.getOrDefault(f, f);
    }

    /** Texto de la habilidad, o vacío si no tiene. */
    public static String habilidad(String h) {
        if (h == null || "NINGUNA".equals(h)) return "";
        return HABILIDAD.getOrDefault(h, h);
    }

    /**
     * Normaliza lo que escribe Claude ("reino del norte", "Scoia'tael", "monstruos") al valor del enum.
     *
     * @return el valor del enum, o null si el texto está vacío
     * @throws IllegalArgumentException si no coincide con ninguno, con la lista de valores válidos
     */
    public static String normalizar(String texto, List<String> validos, String que) {
        if (texto == null || texto.isBlank()) return null;
        String v = texto.trim().toUpperCase(Locale.ROOT).replace("'", "_").replaceAll("[\\s-]+", "_");
        if (validos.contains(v)) return v;
        throw new IllegalArgumentException("'" + texto + "' no es un valor válido para " + que.toLowerCase(Locale.ROOT) + ". Valores válidos: " + String.join(", ", validos) + ".");
    }
}
