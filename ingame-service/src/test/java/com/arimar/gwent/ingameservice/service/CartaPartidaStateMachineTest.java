package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.domain.enums.ZonaCarta;
import com.arimar.gwent.ingameservice.entity.CartaPartida;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.function.BiConsumer;
import java.util.stream.Stream;

import static com.arimar.gwent.ingameservice.domain.enums.ZonaCarta.*;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.cartaEn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/** Plan de tests de partidas, §5.1 (SM-01 a SM-09). */
@DisplayName("CartaPartidaStateMachine")
class CartaPartidaStateMachineTest {

    private final CartaPartidaStateMachine sm = new CartaPartidaStateMachine();

    /** Operación de la máquina de estados aplicada a una carta. */
    private interface Operacion extends BiConsumer<CartaPartidaStateMachine, CartaPartida> {
    }

    // Para probar una transición X → Y prohibida basta con cualquier método cuyo destino sea Y:
    // la máquina valida el par (origen, destino), no qué método se llamó.
    private static Operacion haciaZona(ZonaCarta destino) {
        return switch (destino) {
            case MANO -> CartaPartidaStateMachine::robar;
            case MAZO -> CartaPartidaStateMachine::devolverAlMazo;
            case CAMPO -> (sm, c) -> sm.jugar(c, FilaCarta.CUERPO_A_CUERPO);
            case CEMENTERIO -> CartaPartidaStateMachine::descartar;
        };
    }

    @Nested
    @DisplayName("Transiciones permitidas")
    class Permitidas {

        static Stream<Arguments> permitidas() {
            return Stream.of(
                    arguments("robar", MAZO, MANO, (Operacion) CartaPartidaStateMachine::robar),
                    arguments("devolverAlMazo", MANO, MAZO, (Operacion) CartaPartidaStateMachine::devolverAlMazo),
                    arguments("jugar", MANO, CAMPO, (Operacion) (sm, c) -> sm.jugar(c, FilaCarta.DISTANCIA)),
                    arguments("usarInstantaneo", MANO, CEMENTERIO, (Operacion) CartaPartidaStateMachine::usarInstantaneo),
                    arguments("descartar", CAMPO, CEMENTERIO, (Operacion) CartaPartidaStateMachine::descartar),
                    arguments("retornarAMano", CAMPO, MANO, (Operacion) CartaPartidaStateMachine::retornarAMano),
                    arguments("revivirCarta", CEMENTERIO, CAMPO, (Operacion) (sm, c) -> sm.revivirCarta(c, FilaCarta.ASEDIO)),
                    arguments("tomarDelCementerio", CEMENTERIO, MANO, (Operacion) CartaPartidaStateMachine::tomarDelCementerio),
                    arguments("devolverCementerioAlMazo", CEMENTERIO, MAZO, (Operacion) CartaPartidaStateMachine::devolverCementerioAlMazo)
            );
        }

        @ParameterizedTest(name = "SM-01 {0}: {1} → {2}")
        @MethodSource("permitidas")
        void cambiaLaZonaAlDestino(String metodo, ZonaCarta origen, ZonaCarta destino, Operacion op) {
            CartaPartida carta = cartaEn(origen, origen == CAMPO ? FilaCarta.CUERPO_A_CUERPO : null);

            op.accept(sm, carta);

            assertThat(carta.getZona()).isEqualTo(destino);
        }
    }

    @Nested
    @DisplayName("Transiciones prohibidas")
    class Prohibidas {

        static Stream<Arguments> prohibidas() {
            return Stream.of(
                    arguments(MAZO, CAMPO),
                    arguments(MAZO, CEMENTERIO),
                    arguments(MAZO, MAZO),
                    arguments(MANO, MANO),
                    arguments(CAMPO, MAZO),
                    arguments(CAMPO, CAMPO),
                    arguments(CEMENTERIO, CEMENTERIO)
            );
        }

        @ParameterizedTest(name = "SM-02 {0} → {1} lanza IllegalStateException y no cambia la zona")
        @MethodSource("prohibidas")
        void lanzaYNoCambiaLaZona(ZonaCarta origen, ZonaCarta destino) {
            FilaCarta filaOriginal = origen == CAMPO ? FilaCarta.ASEDIO : null;
            CartaPartida carta = cartaEn(origen, filaOriginal);

            assertThatThrownBy(() -> haciaZona(destino).accept(sm, carta))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(origen + " → " + destino)
                    .hasMessageContaining("cartaPartidaId=" + carta.getId());

            assertThat(carta.getZona()).isEqualTo(origen);
            assertThat(carta.getFilaEnCampo()).isEqualTo(filaOriginal);
        }

        @Test
        @DisplayName("Cubren, junto con las permitidas, las 16 combinaciones de zonas")
        void cubrenTodasLasCombinaciones() {
            long total = Permitidas.permitidas().count() + prohibidas().count();
            assertThat(total).isEqualTo((long) ZonaCarta.values().length * ZonaCarta.values().length);
        }
    }

    @Nested
    @DisplayName("Efecto sobre filaEnCampo")
    class FilaEnCampo {

        @Test
        @DisplayName("SM-03 jugar fija la fila indicada")
        void jugarFijaLaFila() {
            CartaPartida carta = cartaEn(MANO, null);

            sm.jugar(carta, FilaCarta.DISTANCIA);

            assertThat(carta.getFilaEnCampo()).isEqualTo(FilaCarta.DISTANCIA);
        }

        @Test
        @DisplayName("SM-04 jugar con fila null (especiales instantáneos) deja la carta en CAMPO sin fila")
        void jugarSinFila() {
            CartaPartida carta = cartaEn(MANO, null);

            sm.jugar(carta, null);

            assertThat(carta.getZona()).isEqualTo(CAMPO);
            assertThat(carta.getFilaEnCampo()).isNull();
        }

        @Test
        @DisplayName("SM-05 descartar limpia la fila")
        void descartarLimpiaLaFila() {
            CartaPartida carta = cartaEn(CAMPO, FilaCarta.ASEDIO);

            sm.descartar(carta);

            assertThat(carta.getFilaEnCampo()).isNull();
        }

        @Test
        @DisplayName("SM-10 descartar y usarInstantaneo le quitan la transformación (DT-19, HA-31)")
        void cementerioQuitaTransformacion() {
            CartaPartida enCampo = cartaEn(CAMPO, FilaCarta.ASEDIO);
            enCampo.setTransformado(true);
            CartaPartida enMano = cartaEn(MANO, null);
            enMano.setTransformado(true);

            sm.descartar(enCampo);
            sm.usarInstantaneo(enMano);

            assertThat(enCampo.isTransformado()).isFalse();
            assertThat(enMano.isTransformado()).isFalse();
        }

        @Test
        @DisplayName("SM-06 retornarAMano limpia la fila")
        void retornarAManoLimpiaLaFila() {
            CartaPartida carta = cartaEn(CAMPO, FilaCarta.DISTANCIA);

            sm.retornarAMano(carta);

            assertThat(carta.getFilaEnCampo()).isNull();
        }

        @Test
        @DisplayName("SM-07 revivirCarta fija la fila indicada")
        void revivirFijaLaFila() {
            CartaPartida carta = cartaEn(CEMENTERIO, null);

            sm.revivirCarta(carta, FilaCarta.ASEDIO);

            assertThat(carta.getZona()).isEqualTo(CAMPO);
            assertThat(carta.getFilaEnCampo()).isEqualTo(FilaCarta.ASEDIO);
        }

        static Stream<Arguments> noTocanLaFila() {
            return Stream.of(
                    arguments("usarInstantaneo", MANO, (Operacion) CartaPartidaStateMachine::usarInstantaneo),
                    arguments("tomarDelCementerio", CEMENTERIO, (Operacion) CartaPartidaStateMachine::tomarDelCementerio),
                    arguments("devolverCementerioAlMazo", CEMENTERIO, (Operacion) CartaPartidaStateMachine::devolverCementerioAlMazo),
                    arguments("robar", MAZO, (Operacion) CartaPartidaStateMachine::robar),
                    arguments("devolverAlMazo", MANO, (Operacion) CartaPartidaStateMachine::devolverAlMazo)
            );
        }

        // Documenta el comportamiento actual: estos métodos no limpian filaEnCampo.
        // En el flujo real la carta ya llega con fila null, así que no tiene efecto visible.
        @ParameterizedTest(name = "SM-08 {0} no modifica filaEnCampo")
        @MethodSource("noTocanLaFila")
        void noModificanLaFila(String metodo, ZonaCarta origen, Operacion op) {
            CartaPartida carta = cartaEn(origen, FilaCarta.DISTANCIA);

            op.accept(sm, carta);

            assertThat(carta.getFilaEnCampo()).isEqualTo(FilaCarta.DISTANCIA);
        }
    }

    @Nested
    @DisplayName("Datos inválidos")
    class DatosInvalidos {

        // Regresión DT-19: antes fallaba (ver docs/deuda-tecnica.md#dt-19).
        @Test
        @DisplayName("SM-09 una carta sin zona lanza IllegalStateException, no NullPointerException")
        void cartaSinZona() {
            CartaPartida carta = cartaEn(MANO, null);
            carta.setZona(null);

            assertThatThrownBy(() -> sm.robar(carta))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("null → MANO");
        }
    }
}
