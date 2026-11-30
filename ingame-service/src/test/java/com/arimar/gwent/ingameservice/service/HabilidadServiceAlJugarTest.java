package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta;
import com.arimar.gwent.ingameservice.dto.JugarCartaRequest;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.CartaPartida;
import com.arimar.gwent.ingameservice.entity.Partida;
import com.arimar.gwent.ingameservice.support.MesaEnMemoria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.arimar.gwent.ingameservice.domain.enums.FilaCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.ZonaCarta.*;
import static com.arimar.gwent.ingameservice.support.GameAsserts.assertStatus;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY;

/**
 * Plan de tests de partidas, §5.3 (HA-01 a HA-93).
 *
 * <p>Cada test simula lo que hace {@code PartidaService.jugarCarta()} antes de llamar a
 * {@code procesarAlJugar}: la carta jugada ya está en CAMPO, en su fila (o con fila {@code null}
 * para los especiales instantáneos: Señuelo, Buen clima, Scorch).
 */
@DisplayName("HabilidadService — habilidades al jugar")
class HabilidadServiceAlJugarTest {

    private final MesaEnMemoria mesa = new MesaEnMemoria();
    private final HabilidadService service =
            new HabilidadService(mesa.repo, new CartaPartidaStateMachine(), new Random(42));
    private final Partida partida = partidaEnCurso();

    // ==================== helpers ====================

    private CartaPartida enCampo(UUID jugador, CartaCatalogo cat, FilaCarta fila) {
        return mesa.poner(partida, jugador, cat, CAMPO, fila);
    }

    private CartaPartida en(UUID jugador, CartaCatalogo cat, com.arimar.gwent.ingameservice.domain.enums.ZonaCarta zona) {
        return mesa.poner(partida, jugador, cat, zona, null);
    }

    private void jugar(CartaPartida carta) {
        jugar(carta, new JugarCartaRequest());
    }

    private void jugar(CartaPartida carta, JugarCartaRequest req) {
        req.setCartaPartidaId(carta.getId());
        service.procesarAlJugar(carta, partida, carta.getJugadorId(), req);
    }

    private static JugarCartaRequest reviviendo(Long id, FilaCarta fila) {
        JugarCartaRequest req = new JugarCartaRequest();
        req.setReviveCartaId(id);
        req.setReviveFila(fila);
        return req;
    }

    private static JugarCartaRequest apuntandoA(Long targetId) {
        JugarCartaRequest req = new JugarCartaRequest();
        req.setTargetCartaId(targetId);
        return req;
    }

    private static CartaCatalogo unidadCon(String nombre, FilaCarta fila, int fuerza, HabilidadCarta h) {
        return conHabilidad(unidad(nombre, fila, fuerza), h);
    }

    private CartaPartida slotLateral(UUID jugador, HabilidadCarta h, FilaCarta fila) {
        CartaPartida cp = enCampo(jugador, especial("Soporte " + h, h), fila);
        cp.setEsSlotLateral(true);
        return cp;
    }

    // ==================== sin habilidad activa ====================

    @Test
    @DisplayName("HA-01 una carta sin habilidad activa no toca el repositorio")
    void sinHabilidadActiva() {
        CartaPartida carta = enCampo(J1, unidad("Soldado", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO);

        jugar(carta);

        verifyNoInteractions(mesa.repo);
    }

    // ==================== ESPIA ====================

    @Nested
    @DisplayName("ESPIA")
    class Espia {

        @Test
        @DisplayName("HA-10 pasa al campo rival en su fila y el que la juega roba 2")
        void pasaAlRivalYRoba2() {
            CartaPartida espia = enCampo(J1, unidadCon("Espía", ASEDIO, 4, ESPIA), ASEDIO);
            mesa.llenarMazo(partida, J1, unidad("Relleno", CUERPO_A_CUERPO, 1), 5);

            jugar(espia);

            assertThat(espia.getJugadorId()).isEqualTo(J2);
            assertThat(espia.getZona()).isEqualTo(CAMPO);
            assertThat(espia.getFilaEnCampo()).isEqualTo(ASEDIO);
            assertThat(mesa.en(J1, MANO)).hasSize(2);
            assertThat(mesa.en(J1, MAZO)).hasSize(3);
            assertThat(mesa.en(J2, MANO)).isEmpty();
        }

        @Test
        @DisplayName("HA-11 con 1 carta en el mazo roba 1")
        void mazoConUnaCarta() {
            CartaPartida espia = enCampo(J1, unidadCon("Espía", ASEDIO, 4, ESPIA), ASEDIO);
            mesa.llenarMazo(partida, J1, unidad("Relleno", CUERPO_A_CUERPO, 1), 1);

            jugar(espia);

            assertThat(mesa.en(J1, MANO)).hasSize(1);
            assertThat(mesa.en(J1, MAZO)).isEmpty();
        }

        @Test
        @DisplayName("HA-12 con el mazo vacío no roba ni falla")
        void mazoVacio() {
            CartaPartida espia = enCampo(J1, unidadCon("Espía", ASEDIO, 4, ESPIA), ASEDIO);

            jugar(espia);

            assertThat(espia.getJugadorId()).isEqualTo(J2);
            assertThat(mesa.en(J1, MANO)).isEmpty();
        }

        @Test
        @DisplayName("HA-13 si lo juega J2, pasa al campo de J1 y roba J2")
        void jugadoPorJ2() {
            CartaPartida espia = enCampo(J2, unidadCon("Espía", ASEDIO, 4, ESPIA), ASEDIO);
            mesa.llenarMazo(partida, J2, unidad("Relleno", CUERPO_A_CUERPO, 1), 3);

            jugar(espia);

            assertThat(espia.getJugadorId()).isEqualTo(J1);
            assertThat(mesa.en(J2, MANO)).hasSize(2);
        }
    }

    // ==================== MEDICO ====================

    @Nested
    @DisplayName("MEDICO")
    class Medico {

        private final CartaPartida medico = enCampo(J1, unidadCon("Médica", DISTANCIA, 5, MEDICO), DISTANCIA);

        @Test
        @DisplayName("HA-20 sin reviveCartaId no hace nada")
        void sinObjetivo() {
            jugar(medico, reviviendo(null, null));

            verify(mesa.repo, never()).findById(any());
        }

        @Test
        @DisplayName("HA-21 revive una unidad no héroe del cementerio propio en su fila")
        void revive() {
            CartaPartida caida = en(J1, unidad("Caído", ASEDIO, 6), CEMENTERIO);

            jugar(medico, reviviendo(caida.getId(), null));

            assertThat(caida.getZona()).isEqualTo(CAMPO);
            assertThat(caida.getFilaEnCampo()).isEqualTo(ASEDIO);
        }

        @Test
        @DisplayName("HA-21b para una carta de fila fija ignora reviveFila")
        void ignoraReviveFilaEnFilaFija() {
            CartaPartida caida = en(J1, unidad("Caído", ASEDIO, 6), CEMENTERIO);

            jugar(medico, reviviendo(caida.getId(), CUERPO_A_CUERPO));

            assertThat(caida.getFilaEnCampo()).isEqualTo(ASEDIO);
        }

        @Test
        @DisplayName("HA-22 una carta AGIL revive en la fila pedida")
        void agilConFila() {
            CartaPartida caida = en(J1, unidad("Ágil", AGIL, 4), CEMENTERIO);

            jugar(medico, reviviendo(caida.getId(), DISTANCIA));

            assertThat(caida.getZona()).isEqualTo(CAMPO);
            assertThat(caida.getFilaEnCampo()).isEqualTo(DISTANCIA);
        }

        @Test
        @DisplayName("HA-23 una carta AGIL sin reviveFila → 422")
        void agilSinFila() {
            CartaPartida caida = en(J1, unidad("Ágil", AGIL, 4), CEMENTERIO);

            assertStatus(() -> jugar(medico, reviviendo(caida.getId(), null)),
                    UNPROCESSABLE_ENTITY, "Agile cards require a row");
            assertThat(caida.getZona()).isEqualTo(CEMENTERIO);
        }

        @Test
        @DisplayName("HA-24 una carta AGIL en ASEDIO → 422")
        void agilEnAsedio() {
            CartaPartida caida = en(J1, unidad("Ágil", AGIL, 4), CEMENTERIO);

            assertStatus(() -> jugar(medico, reviviendo(caida.getId(), ASEDIO)),
                    UNPROCESSABLE_ENTITY, "only be placed on CUERPO_A_CUERPO or DISTANCIA");
        }

        @Test
        @DisplayName("HA-25 objetivo inexistente → 404")
        void inexistente() {
            assertStatus(() -> jugar(medico, reviviendo(999_999L, null)), NOT_FOUND, "Card to revive not found");
        }

        @Test
        @DisplayName("HA-26 objetivo del cementerio rival → 422")
        void delRival() {
            CartaPartida caida = en(J2, unidad("Caído", ASEDIO, 6), CEMENTERIO);

            assertStatus(() -> jugar(medico, reviviendo(caida.getId(), null)),
                    UNPROCESSABLE_ENTITY, "does not belong to you");
        }

        @Test
        @DisplayName("HA-27 objetivo de otra partida → 422")
        void otraPartida() {
            CartaPartida ajena = mesa.poner(partidaEnCurso(), J1, unidad("Caído", ASEDIO, 6), CEMENTERIO, null);

            assertStatus(() -> jugar(medico, reviviendo(ajena.getId(), null)),
                    UNPROCESSABLE_ENTITY, "not in this match");
        }

        @Test
        @DisplayName("HA-28 objetivo que no está en el cementerio → 422")
        void noEstaEnCementerio() {
            CartaPartida enMano = en(J1, unidad("En mano", ASEDIO, 6), MANO);

            assertStatus(() -> jugar(medico, reviviendo(enMano.getId(), null)),
                    UNPROCESSABLE_ENTITY, "not in your graveyard");
        }

        @Test
        @DisplayName("HA-29 objetivo héroe → 422")
        void objetivoHeroe() {
            CartaPartida caido = en(J1, heroe("Héroe", ASEDIO, 10), CEMENTERIO);

            assertStatus(() -> jugar(medico, reviviendo(caido.getId(), null)),
                    UNPROCESSABLE_ENTITY, "Cannot revive hero");
        }

        @Test
        @DisplayName("HA-29b objetivo que no es UNIDAD → 422")
        void noUnidad() {
            CartaPartida especial = en(J1, especial("Scorch", SCORCH), CEMENTERIO);

            assertStatus(() -> jugar(medico, reviviendo(especial.getId(), null)),
                    UNPROCESSABLE_ENTITY, "Can only revive unit cards");
        }

        @Test
        @DisplayName("HA-30 revivir una carta con MUSTER no dispara MUSTER (AbilityRules)")
        void reviveMusterSinCadena() {
            CartaCatalogo musterCat = unidadCon("Grupo", CUERPO_A_CUERPO, 3, MUSTER);
            CartaPartida caida = en(J1, musterCat, CEMENTERIO);
            List<CartaPartida> copias = mesa.llenarMazo(partida, J1, musterCat, 2);

            jugar(medico, reviviendo(caida.getId(), null));

            assertThat(caida.getZona()).isEqualTo(CAMPO);
            assertThat(copias).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(MAZO));
        }

        // AbilityRules.md, "MEDICO revive Berserker transformado": el flag debe resetearse a false.
        // Hoy ningún código pone transformado = false, así que el revivido conserva la fuerza transformada.
        @Test
        @Tag("bug-conocido")
        @DisplayName("HA-31 revivir un Berserker transformado lo deja sin transformar")
        void reviveBerserkerSinTransformar() {
            CartaPartida caido = en(J1, berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CEMENTERIO);
            caido.setTransformado(true);

            jugar(medico, reviviendo(caido.getId(), null));

            assertThat(caido.isTransformado()).isFalse();
        }
    }

    // ==================== MUSTER ====================

    @Nested
    @DisplayName("MUSTER")
    class Muster {

        private final CartaCatalogo grupo = unidadCon("Grupo", CUERPO_A_CUERPO, 3, MUSTER);

        // Regresión DT-20: antes lanzaba IllegalStateException (MAZO → CAMPO) y la jugada daba 500.
        @Test
        @DisplayName("HA-40 las copias del mazo van al campo en la fila de la jugada; la de la mano no")
        void copiasDelMazo() {
            CartaPartida jugada = enCampo(J1, grupo, CUERPO_A_CUERPO);
            List<CartaPartida> delMazo = mesa.llenarMazo(partida, J1, grupo, 2);
            CartaPartida enMano = en(J1, grupo, MANO);

            jugar(jugada);

            assertThat(delMazo).allSatisfy(c -> {
                assertThat(c.getZona()).isEqualTo(CAMPO);
                assertThat(c.getFilaEnCampo()).isEqualTo(CUERPO_A_CUERPO);
            });
            assertThat(enMano.getZona()).isEqualTo(MANO);
        }

        @Test
        @DisplayName("HA-41 sin copias en el mazo no pasa nada")
        void sinCopias() {
            CartaPartida jugada = enCampo(J1, grupo, CUERPO_A_CUERPO);
            CartaPartida otra = mesa.llenarMazo(partida, J1, unidadCon("Otro", CUERPO_A_CUERPO, 3, MUSTER), 1).get(0);

            jugar(jugada);

            assertThat(otra.getZona()).isEqualTo(MAZO);
        }

        @Test
        @DisplayName("HA-42 no mueve copias del mazo rival")
        void noMueveDelRival() {
            CartaPartida jugada = enCampo(J1, grupo, CUERPO_A_CUERPO);
            List<CartaPartida> delRival = mesa.llenarMazo(partida, J2, grupo, 2);

            jugar(jugada);

            assertThat(delRival).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(MAZO));
        }
    }

    // ==================== DECOY ====================

    @Nested
    @DisplayName("DECOY (Señuelo)")
    class Senuelo {

        private final CartaPartida senuelo = enCampo(J1, especial("Señuelo", DECOY), null);

        @Test
        @DisplayName("HA-50 sin targetCartaId → 422")
        void sinObjetivo() {
            assertStatus(() -> jugar(senuelo, apuntandoA(null)), UNPROCESSABLE_ENTITY, "DECOY requires a target");
        }

        @Test
        @DisplayName("HA-51 la unidad vuelve a la mano y el Señuelo ocupa su fila")
        void intercambia() {
            CartaPartida objetivo = enCampo(J1, unidad("Arquero", DISTANCIA, 5), DISTANCIA);

            jugar(senuelo, apuntandoA(objetivo.getId()));

            assertThat(objetivo.getZona()).isEqualTo(MANO);
            assertThat(objetivo.getFilaEnCampo()).isNull();
            assertThat(senuelo.getZona()).isEqualTo(CAMPO);
            assertThat(senuelo.getFilaEnCampo()).isEqualTo(DISTANCIA);
        }

        @Test
        @DisplayName("HA-52 objetivo inexistente → 404")
        void inexistente() {
            assertStatus(() -> jugar(senuelo, apuntandoA(999_999L)), NOT_FOUND, "Target card not found");
        }

        @Test
        @DisplayName("HA-53 objetivo del rival → 422")
        void delRival() {
            CartaPartida objetivo = enCampo(J2, unidad("Rival", DISTANCIA, 5), DISTANCIA);

            assertStatus(() -> jugar(senuelo, apuntandoA(objetivo.getId())),
                    UNPROCESSABLE_ENTITY, "does not belong to you");
            assertThat(objetivo.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("HA-54 objetivo de otra partida → 422")
        void otraPartida() {
            CartaPartida ajena = mesa.poner(partidaEnCurso(), J1, unidad("Ajena", DISTANCIA, 5), CAMPO, DISTANCIA);

            assertStatus(() -> jugar(senuelo, apuntandoA(ajena.getId())), UNPROCESSABLE_ENTITY, "not in this match");
        }

        @Test
        @DisplayName("HA-55 objetivo que no está en el campo → 422")
        void noEstaEnCampo() {
            CartaPartida enMano = en(J1, unidad("En mano", DISTANCIA, 5), MANO);

            assertStatus(() -> jugar(senuelo, apuntandoA(enMano.getId())), UNPROCESSABLE_ENTITY, "not on the field");
        }

        @Test
        @DisplayName("HA-55b objetivo héroe → 422")
        void objetivoHeroe() {
            CartaPartida objetivo = enCampo(J1, heroe("Geralt", CUERPO_A_CUERPO, 15), CUERPO_A_CUERPO);

            assertStatus(() -> jugar(senuelo, apuntandoA(objetivo.getId())), UNPROCESSABLE_ENTITY, "Cannot target hero");
        }

        // AbilityRules no lo excluye explícitamente, pero el Señuelo es para "la carta en su propio campo a
        // recuperar" (una unidad). Hoy acepta un clima y lo devuelve a la mano para volver a jugarlo.
        @Test
        @Tag("bug-conocido")
        @DisplayName("HA-56 apuntar a una carta de clima → 422")
        void climaComoObjetivo() {
            CartaPartida escarcha = enCampo(J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO);

            assertStatus(() -> jugar(senuelo, apuntandoA(escarcha.getId())), UNPROCESSABLE_ENTITY, "");
            assertThat(escarcha.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @Tag("bug-conocido")
        @DisplayName("HA-57 apuntar a un Cuerno en el slot lateral → 422")
        void slotLateralComoObjetivo() {
            CartaPartida cuerno = slotLateral(J1, CUERNO_DEL_COMANDANTE, ASEDIO);

            assertStatus(() -> jugar(senuelo, apuntandoA(cuerno.getId())), UNPROCESSABLE_ENTITY, "");
            assertThat(cuerno.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("HA-58 un Berserker transformado vuelve a la mano conservando transformado = true (AbilityRules)")
        void berserkerTransformado() {
            CartaPartida b = enCampo(J1, berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);
            b.setTransformado(true);

            jugar(senuelo, apuntandoA(b.getId()));

            assertThat(b.getZona()).isEqualTo(MANO);
            assertThat(b.isTransformado()).isTrue();
        }
    }

    // ==================== CLIMA_LIMPIO ====================

    @Nested
    @DisplayName("CLIMA_LIMPIO (Buen clima)")
    class BuenClima {

        private final CartaPartida buenClima = enCampo(J1, especial("Buen clima", CLIMA_LIMPIO), null);

        @Test
        @DisplayName("HA-60 descarta los climas de ambos campos y a sí mismo; las unidades quedan")
        void descartaClimas() {
            CartaPartida escarcha = enCampo(J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO);
            CartaPartida niebla = enCampo(J2, clima("Niebla", ASEDIO), ASEDIO);
            CartaPartida unidad = enCampo(J2, unidad("Soldado", ASEDIO, 4), ASEDIO);

            jugar(buenClima);

            assertThat(List.of(escarcha, niebla, buenClima)).allSatisfy(c -> {
                assertThat(c.getZona()).isEqualTo(CEMENTERIO);
                assertThat(c.getFilaEnCampo()).isNull();
            });
            assertThat(unidad.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("HA-61 sin clima solo se descarta a sí mismo")
        void sinClima() {
            jugar(buenClima);

            assertThat(buenClima.getZona()).isEqualTo(CEMENTERIO);
        }

        @Test
        @DisplayName("HA-62 no toca climas que están en la mano")
        void climaEnMano() {
            CartaPartida enMano = en(J2, clima("Lluvia", DISTANCIA), MANO);

            jugar(buenClima);

            assertThat(enMano.getZona()).isEqualTo(MANO);
        }

        @Test
        @DisplayName("HA-63 elimina la Tormenta de Skellige")
        void tormenta() {
            CartaPartida tormenta = enCampo(J2, tormentaSkellige(), null);

            jugar(buenClima);

            assertThat(tormenta.getZona()).isEqualTo(CEMENTERIO);
        }
    }

    // ==================== SCORCH ====================

    @Nested
    @DisplayName("SCORCH (global)")
    class ScorchGlobal {

        private final CartaPartida scorch = enCampo(J1, especial("Scorch", SCORCH), null);

        @Test
        @DisplayName("HA-70 total de ambos campos < 10 → no destruye nada")
        void bajoUmbral() {
            CartaPartida a = enCampo(J1, unidad("A", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO);
            CartaPartida b = enCampo(J2, unidad("B", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);

            jugar(scorch);

            assertThat(List.of(a, b)).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(CAMPO));
        }

        // AbilityRules, SCORCH regla 5: la carta Scorch se descarta a sí misma (no permanece en campo).
        // Hoy, si no hay efecto, el return temprano saltea el descarte y queda en CAMPO con fila null.
        @Test
        @Tag("bug-conocido")
        @DisplayName("HA-71 sin efecto, la carta Scorch igual va al cementerio")
        void bajoUmbralSeDescartaIgual() {
            enCampo(J1, unidad("A", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO);

            jugar(scorch);

            assertThat(scorch.getZona()).isEqualTo(CEMENTERIO);
        }

        @Test
        @DisplayName("HA-72 destruye todas las unidades empatadas en la fuerza máxima, de ambos jugadores")
        void destruyeEmpatadas() {
            CartaPartida fuerteJ1 = enCampo(J1, unidad("Fuerte J1", CUERPO_A_CUERPO, 8), CUERPO_A_CUERPO);
            CartaPartida fuerteJ2 = enCampo(J2, unidad("Fuerte J2", DISTANCIA, 8), DISTANCIA);
            CartaPartida debil = enCampo(J1, unidad("Débil", ASEDIO, 3), ASEDIO);

            jugar(scorch);

            assertThat(fuerteJ1.getZona()).isEqualTo(CEMENTERIO);
            assertThat(fuerteJ2.getZona()).isEqualTo(CEMENTERIO);
            assertThat(debil.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("HA-73 los héroes cuentan para el umbral pero no se destruyen")
        void heroesNoSeDestruyen() {
            CartaPartida heroe = enCampo(J1, heroe("Geralt", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);
            CartaPartida dos = enCampo(J1, unidad("Dos", CUERPO_A_CUERPO, 2), CUERPO_A_CUERPO);
            CartaPartida tres = enCampo(J2, unidad("Tres", DISTANCIA, 3), DISTANCIA);

            jugar(scorch);

            assertThat(heroe.getZona()).isEqualTo(CAMPO);
            assertThat(dos.getZona()).isEqualTo(CAMPO);
            assertThat(tres.getZona()).isEqualTo(CEMENTERIO);
        }

        @Test
        @DisplayName("HA-74 usa la fuerza efectiva: una unidad de 6 bajo clima (vale 1) no es la más fuerte")
        void usaFuerzaEfectiva() {
            enCampo(J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO);
            CartaPartida bajoClima = enCampo(J1, unidad("Seis", CUERPO_A_CUERPO, 6), CUERPO_A_CUERPO);
            CartaPartida tres = enCampo(J2, unidad("Tres", DISTANCIA, 3), DISTANCIA);
            enCampo(J2, heroe("Héroe", ASEDIO, 10), ASEDIO);

            jugar(scorch);

            assertThat(bajoClima.getZona()).isEqualTo(CAMPO);
            assertThat(tres.getZona()).isEqualTo(CEMENTERIO);
        }

        @Test
        @DisplayName("HA-75 con efecto, la carta Scorch va al cementerio")
        void conEfectoSeDescarta() {
            enCampo(J1, unidad("Diez", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

            jugar(scorch);

            assertThat(scorch.getZona()).isEqualTo(CEMENTERIO);
        }

        @Test
        @DisplayName("HA-76 una UNIDAD con SCORCH puede destruirse a sí misma si es la más fuerte (AbilityRules: riesgo propio)")
        void unidadConScorchSeAutodestruye() {
            CartaPartida pirata = enCampo(J1, unidadCon("Pirata", CUERPO_A_CUERPO, 9, SCORCH), CUERPO_A_CUERPO);
            CartaPartida rival = enCampo(J2, unidad("Rival", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO);

            jugar(pirata);

            assertThat(pirata.getZona()).isEqualTo(CEMENTERIO);
            assertThat(rival.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("HA-77 un Berserker transformado se evalúa con su fuerza transformada")
        void berserkerTransformado() {
            CartaPartida b = enCampo(J2, berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);
            b.setTransformado(true);
            CartaPartida diez = enCampo(J1, unidad("Diez", DISTANCIA, 10), DISTANCIA);

            jugar(scorch);

            assertThat(b.getZona()).isEqualTo(CEMENTERIO);
            assertThat(diez.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("HA-78 el cuerno cuenta para el umbral: 5 unidades de 1 + cuerno = 10 → activa")
        void cuernoCuentaParaUmbral() {
            List<CartaPartida> unos = List.of(
                    enCampo(J2, unidad("U1", ASEDIO, 1), ASEDIO), enCampo(J2, unidad("U2", ASEDIO, 1), ASEDIO),
                    enCampo(J2, unidad("U3", ASEDIO, 1), ASEDIO), enCampo(J2, unidad("U4", ASEDIO, 1), ASEDIO),
                    enCampo(J2, unidad("U5", ASEDIO, 1), ASEDIO));
            slotLateral(J2, CUERNO_DEL_COMANDANTE, ASEDIO);

            jugar(scorch);

            assertThat(unos).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(CEMENTERIO));
        }
    }

    @Nested
    @DisplayName("SCORCH_FILA")
    class ScorchFila {

        private final CartaPartida verdugo =
                enCampo(J1, unidadCon("Verdugo", CUERPO_A_CUERPO, 5, SCORCH_FILA), CUERPO_A_CUERPO);

        @Test
        @DisplayName("HA-80 fila enemiga ≥ 10 → destruye la más fuerte de esa fila; otras filas intactas")
        void destruyeEnLaFila() {
            CartaPartida seis = enCampo(J2, unidad("Seis", CUERPO_A_CUERPO, 6), CUERPO_A_CUERPO);
            CartaPartida cuatro = enCampo(J2, unidad("Cuatro", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO);
            CartaPartida otraFila = enCampo(J2, unidad("Ocho", DISTANCIA, 8), DISTANCIA);

            jugar(verdugo);

            assertThat(seis.getZona()).isEqualTo(CEMENTERIO);
            assertThat(cuatro.getZona()).isEqualTo(CAMPO);
            assertThat(otraFila.getZona()).isEqualTo(CAMPO);
            assertThat(verdugo.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("HA-81 fila enemiga < 10 → sin efecto")
        void bajoUmbral() {
            CartaPartida cinco = enCampo(J2, unidad("Cinco", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);
            CartaPartida cuatro = enCampo(J2, unidad("Cuatro", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO);

            jugar(verdugo);

            assertThat(List.of(cinco, cuatro)).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(CAMPO));
        }

        @Test
        @DisplayName("HA-82 el cuerno enemigo cuenta: 3 + 3 con cuerno = 12 → destruye ambas")
        void cuernoEnemigoCuenta() {
            CartaPartida a = enCampo(J2, unidad("A", CUERPO_A_CUERPO, 3), CUERPO_A_CUERPO);
            CartaPartida b = enCampo(J2, unidad("B", CUERPO_A_CUERPO, 3), CUERPO_A_CUERPO);
            slotLateral(J2, CUERNO_DEL_COMANDANTE, CUERPO_A_CUERPO);

            jugar(verdugo);

            assertThat(List.of(a, b)).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(CEMENTERIO));
        }

        @Test
        @DisplayName("HA-83 no toca las unidades propias de la misma fila")
        void noTocaPropias() {
            CartaPartida propia = enCampo(J1, unidad("Propia", CUERPO_A_CUERPO, 9), CUERPO_A_CUERPO);
            enCampo(J2, unidad("Rival", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

            jugar(verdugo);

            assertThat(propia.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("HA-84 los héroes enemigos cuentan para el umbral pero no se destruyen")
        void heroeCuentaNoSeDestruye() {
            CartaPartida heroe = enCampo(J2, heroe("Héroe", CUERPO_A_CUERPO, 8), CUERPO_A_CUERPO);
            CartaPartida dos = enCampo(J2, unidad("Dos", CUERPO_A_CUERPO, 2), CUERPO_A_CUERPO);

            jugar(verdugo);

            assertThat(heroe.getZona()).isEqualTo(CAMPO);
            assertThat(dos.getZona()).isEqualTo(CEMENTERIO);
        }
    }

    // ==================== BERSERKER / MARDROEME ====================

    @Nested
    @DisplayName("BERSERKER y MARDROEME")
    class BerserkerMardroeme {

        @Test
        @DisplayName("HA-90 Berserker jugado con Mardroeme ya en su fila → se transforma")
        void berserkerDespues() {
            slotLateral(J1, MARDROEME, CUERPO_A_CUERPO);
            CartaPartida b = enCampo(J1, berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);

            jugar(b);

            assertThat(b.isTransformado()).isTrue();
        }

        @Test
        @DisplayName("HA-91 Mardroeme en otra fila → no se transforma")
        void mardroemeOtraFila() {
            slotLateral(J1, MARDROEME, DISTANCIA);
            CartaPartida b = enCampo(J1, berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);

            jugar(b);

            assertThat(b.isTransformado()).isFalse();
        }

        @Test
        @DisplayName("HA-91b Mardroeme del rival en la misma fila → no se transforma")
        void mardroemeDelRival() {
            slotLateral(J2, MARDROEME, CUERPO_A_CUERPO);
            CartaPartida b = enCampo(J1, berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);

            jugar(b);

            assertThat(b.isTransformado()).isFalse();
        }

        @Test
        @DisplayName("HA-92 Mardroeme transforma los Berserkers de su fila, no los de otra")
        void mardroemeDespues() {
            CartaPartida b1 = enCampo(J1, berserker("B1", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);
            CartaPartida b2 = enCampo(J1, berserker("B2", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);
            CartaPartida otraFila = enCampo(J1, berserker("B3", DISTANCIA, 4, 14), DISTANCIA);
            CartaPartida mardroeme = slotLateral(J1, MARDROEME, CUERPO_A_CUERPO);

            jugar(mardroeme);

            assertThat(b1.isTransformado()).isTrue();
            assertThat(b2.isTransformado()).isTrue();
            assertThat(otraFila.isTransformado()).isFalse();
        }

        @Test
        @DisplayName("HA-93 Mardroeme sin fila → sin efecto y sin consultar el repositorio")
        void mardroemeSinFila() {
            CartaPartida mardroeme = enCampo(J1, especial("Mardroeme", MARDROEME), null);

            jugar(mardroeme);

            verifyNoInteractions(mesa.repo);
        }
    }
}
