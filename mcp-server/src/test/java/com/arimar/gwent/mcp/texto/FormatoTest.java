package com.arimar.gwent.mcp.texto;

import com.arimar.gwent.mcp.bff.dto.Dto.Carta;
import com.arimar.gwent.mcp.bff.dto.Dto.CartaPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.JugadorPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.Mazo;
import com.arimar.gwent.mcp.bff.dto.Dto.MazoCarta;
import com.arimar.gwent.mcp.bff.dto.Dto.Partida;
import com.arimar.gwent.mcp.bff.dto.Dto.Ronda;
import com.arimar.gwent.mcp.bff.dto.Dto.Tablero;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Textos y Formato: lo que lee Claude")
class FormatoTest {

    private static final String YO = "yo-uuid";
    private static final String RIVAL = "rival-uuid";

    private static CartaPartida cp(long id, String nombre, String tipo, String fila, Integer fuerza, String habilidad, boolean heroe) {
        return new CartaPartida(id, id, nombre, "REINO_DEL_NORTE", tipo, fila, fuerza, null, habilidad, heroe, false, false);
    }

    private static Tablero tablero(List<CartaPartida> cac, int fuerzaCac, CartaPartida lateralCac) {
        return new Tablero(cac, List.of(), List.of(), fuerzaCac, 0, 0, lateralCac, null, null);
    }

    private static JugadorPartida jugador(String id, List<CartaPartida> mano, Tablero t, boolean paso, boolean mulligan) {
        return new JugadorPartida(id, 2, paso, mulligan, mano, mano == null ? 6 : mano.size(), 12, t, List.of(),
                t.fuerzaCuerpoACuerpo(), cp(99, "Aldora", "LIDER", null, null, "LIDER_DOUBLE_SIEGE", true), false, null);
    }

    private static Partida partida(String estado, boolean miTurno, JugadorPartida yo, JugadorPartida rival) {
        return new Partida(7, estado, 1, miTurno, yo, rival, List.of(), List.of(), null, null, false);
    }

    @Nested
    @DisplayName("Textos.normalizar acepta lo que escribe Claude")
    class Normalizar {

        @Test
        void variantesDeEscritura() {
            assertThat(Textos.normalizar("reino del norte", Textos.FACCIONES, "Facción")).isEqualTo("REINO_DEL_NORTE");
            assertThat(Textos.normalizar("Scoia'tael", Textos.FACCIONES, "Facción")).isEqualTo("SCOIA_TAEL");
            assertThat(Textos.normalizar("  unidad ", Textos.TIPOS, "Tipo")).isEqualTo("UNIDAD");
            assertThat(Textos.normalizar(null, Textos.TIPOS, "Tipo")).isNull();
        }

        @Test
        void desconocidoExplicaLosValoresValidos() {
            assertThatThrownBy(() -> Textos.normalizar("elfos", Textos.FACCIONES, "Facción"))
                    .hasMessageContaining("'elfos' no es un valor válido para facción").hasMessageContaining("SCOIA_TAEL");
        }
    }

    @Nested
    @DisplayName("Cartas y mazos")
    class CartasYMazos {

        @Test
        void cartaEnUnaLineaConIdYHabilidadExplicada() {
            Carta c = new Carta(4, "Infante de la muralla", "REINO_DEL_NORTE", "UNIDAD", "CUERPO_A_CUERPO", 4, "VINCULO_ESTRECHO", false, 3);

            assertThat(Formato.carta(c)).isEqualTo("[id 4] Infante de la muralla — unidad de cuerpo a cuerpo, fuerza 4. "
                    + "Vínculo: su fuerza se multiplica por las copias en la misma fila");
        }

        @Test
        void mazoDiceCuantasUnidadesFaltan() {
            Carta u = new Carta(1, "Escudero", "REINO_DEL_NORTE", "UNIDAD", "CUERPO_A_CUERPO", 5, "NINGUNA", false, 3);
            Mazo m = new Mazo(18, "Mazo A", "REINO_DEL_NORTE", "INACTIVO", null, List.of(new MazoCarta(1, 3, u)), 3);

            assertThat(Formato.mazo(m))
                    .contains("Mazo [id 18] Mazo A — Reino del norte, INACTIVO")
                    .contains("Unidades: 3 de 22 mínimas (faltan 19)")
                    .contains("3× [id 1] Escudero");
        }

        @Test
        void catalogoMuestraCopiasPropias() {
            Carta a = new Carta(1, "A", "NEUTRAL", "UNIDAD", "ASEDIO", 6, "NINGUNA", false, 2);
            Carta b = new Carta(2, "B", "MONSTRUOS", "UNIDAD", "ASEDIO", 3, "MUSTER", false, 3);

            String texto = Formato.catalogo(List.of(a, b), Map.of(1L, 2), "");

            assertThat(texto).contains("[id 1] A").contains("(tenés 2 de 2)").contains("(tenés 0 de 3)");
            assertThat(texto.indexOf("Monstruos:")).as("facciones antes que neutrales").isLessThan(texto.indexOf("Neutral:"));
        }
    }

    @Nested
    @DisplayName("Partida")
    class PartidaTexto {

        private final CartaPartida escudero = cp(501, "Escudero veterano", "UNIDAD", "CUERPO_A_CUERPO", 5, "NINGUNA", false);
        private final CartaPartida batidor = cp(812, "Batidor del bosque", "UNIDAD", "AGIL", 5, "NINGUNA", false);
        private final CartaPartida cuerno = cp(820, "Cuerno de guerra", "ESPECIAL", null, null, "CUERNO_DEL_COMANDANTE", false);

        @Test
        void situacionSegunEstado() {
            JugadorPartida yo = jugador(YO, List.of(), tablero(List.of(), 0, null), false, false);
            JugadorPartida rival = jugador(RIVAL, null, tablero(List.of(), 0, null), false, true);

            assertThat(Formato.situacion(partida("MULLIGAN", false, yo, rival), "Bea")).contains("podés cambiar hasta 2 cartas");
            assertThat(Formato.situacion(partida("EN_CURSO", true, yo, rival), "Bea")).isEqualTo("EN CURSO: TE TOCA JUGAR");
            assertThat(Formato.situacion(partida("EN_CURSO", false, yo, rival), "Bea")).isEqualTo("EN CURSO: turno de Bea");

            JugadorPartida rivalPaso = jugador(RIVAL, null, tablero(List.of(), 0, null), true, true);
            assertThat(Formato.situacion(partida("EN_CURSO", true, yo, rivalPaso), "Bea")).contains("Bea ya pasó");
        }

        @Test
        void enElMulliganNoDiceRondaCero() {
            JugadorPartida yo = jugador(YO, List.of(), tablero(List.of(), 0, null), false, false);
            JugadorPartida rival = jugador(RIVAL, null, tablero(List.of(), 0, null), false, false);
            Partida p = new Partida(11, "MULLIGAN", 0, false, yo, rival, List.of(), List.of(), null, null, false);

            assertThat(Formato.partida(p, "Ari#0420", "Bea")).startsWith("Partida 11 — MULLIGAN: podés cambiar");
        }

        @Test
        void terminadaPorAbandono() {
            JugadorPartida yo = jugador(YO, List.of(), tablero(List.of(), 0, null), false, true);
            JugadorPartida rival = jugador(RIVAL, null, tablero(List.of(), 0, null), false, true);
            Partida p = new Partida(7, "TERMINADA", 2, false, yo, rival, List.of(), List.of(), YO, RIVAL, false);

            assertThat(Formato.situacion(p, "Bea")).isEqualTo("TERMINADA: Bea abandonó (ganaste)");
        }

        @Test
        void mesaCompleta() {
            JugadorPartida yo = jugador(YO, List.of(batidor, cuerno), tablero(List.of(escudero), 10, cuerno), false, true);
            JugadorPartida rival = jugador(RIVAL, null, tablero(List.of(), 0, null), false, true);
            Partida p = new Partida(7, "EN_CURSO", 2, true, yo, rival,
                    List.of(new Ronda(1, 20, 15, YO, false)), List.of(cp(900, "Lluvia acida", "CLIMA", "DISTANCIA", null, "NINGUNA", false)),
                    null, null, false);

            String texto = Formato.partida(p, "Ari#0420", "Bea");

            assertThat(texto)
                    .contains("Partida 7 — ronda 2 — EN CURSO: TE TOCA JUGAR")
                    .contains("Vos (Ari#0420): 2/2 vidas, fuerza 10")
                    .contains("líder Aldora (duplica tu asedio el resto de la partida) [disponible]")
                    .contains("Clima en el campo (afecta a los dos): Lluvia acida (distancia)")
                    .contains("cuerpo a cuerpo (10): Escudero veterano 5 [id 501]  [lateral: Cuerno de guerra]")
                    .contains("[id 812] Batidor del bosque — unidad ágil (cuerpo a cuerpo o distancia), fuerza 5")
                    .contains("Ronda 1: 20 a 15 — ganaste");
            assertThat(texto.indexOf("[id 812]")).as("en la mano, unidades antes que especiales").isLessThan(texto.lastIndexOf("[id 820]"));
        }

        @Test
        @DisplayName("un señuelo jugado (sin fuerza) no se muestra como 'null' (lo encontró Claude jugando)")
        void senueloEnElCampo() {
            CartaPartida senuelo = cp(830, "Señuelo", "ESPECIAL", null, null, "DECOY", false);
            JugadorPartida yo = jugador(YO, List.of(), tablero(List.of(escudero, senuelo), 5, null), false, true);
            JugadorPartida rival = jugador(RIVAL, null, tablero(List.of(), 0, null), false, true);

            assertThat(Formato.partida(partida("EN_CURSO", false, yo, rival), "Ari#0420", "Bea"))
                    .contains("Señuelo (sin fuerza) [id 830]").doesNotContain("null");
        }

        @Test
        void laManoDelRivalNoSeMuestra() {
            JugadorPartida yo = jugador(YO, List.of(batidor), tablero(List.of(), 0, null), false, true);
            JugadorPartida rival = jugador(RIVAL, null, tablero(List.of(), 0, null), false, true);

            String texto = Formato.partida(partida("EN_CURSO", false, yo, rival), "Ari#0420", "Bea");

            assertThat(texto).contains("Rival (Bea): 2/2 vidas, fuerza 0, 6 en mano").doesNotContain("mano rival:");
        }
    }
}
