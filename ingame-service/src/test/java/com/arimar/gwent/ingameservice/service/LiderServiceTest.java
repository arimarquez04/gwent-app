package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.domain.enums.Faccion;
import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta;
import com.arimar.gwent.ingameservice.domain.enums.ZonaCarta;
import com.arimar.gwent.ingameservice.dto.UsarLiderRequest;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.CartaPartida;
import com.arimar.gwent.ingameservice.entity.Partida;
import com.arimar.gwent.ingameservice.support.MesaEnMemoria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.*;
import java.util.stream.Stream;

import static com.arimar.gwent.ingameservice.domain.enums.FilaCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.ZonaCarta.*;
import static com.arimar.gwent.ingameservice.support.GameAsserts.assertStatus;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY;

/**
 * Plan de tests de partidas, §5.4 (LS-00 a LS-90).
 *
 * <p>{@link HabilidadService} es real (sobre la misma mesa) porque {@link LiderService} le delega
 * los cálculos de los Scorch de líder; mockearlo obligaría a reescribir esos cálculos en el test.
 */
@DisplayName("LiderService — habilidades de líder")
class LiderServiceTest {

    private final MesaEnMemoria mesa = new MesaEnMemoria();
    private final CartaPartidaStateMachine sm = new CartaPartidaStateMachine();
    private final HabilidadService habilidadService = new HabilidadService(mesa.repo, sm, new Random(42));
    private final LiderService service = new LiderService(mesa.repo, sm, habilidadService, new Random(42));

    // ==================== helpers ====================

    /** Partida en curso con esos líderes; {@code null} = mazo sin líder. */
    private static Partida partidaCon(HabilidadCarta liderJ1, HabilidadCarta liderJ2) {
        return partidaEnCurso(
                mazo(J1, liderJ1 == null ? null : lider(Faccion.NILFGAARD, liderJ1)),
                mazo(J2, liderJ2 == null ? null : lider(Faccion.MONSTRUOS, liderJ2)));
    }

    private static Partida partidaCon(HabilidadCarta liderJ1) {
        return partidaCon(liderJ1, null);
    }

    private CartaPartida poner(Partida p, UUID jugador, CartaCatalogo cat, ZonaCarta zona) {
        return mesa.poner(p, jugador, cat, zona, null);
    }

    private CartaPartida enCampo(Partida p, UUID jugador, CartaCatalogo cat, FilaCarta fila) {
        return mesa.poner(p, jugador, cat, CAMPO, fila);
    }

    private static UsarLiderRequest objetivo(Long id) {
        UsarLiderRequest req = new UsarLiderRequest();
        req.setTargetCartaPartidaId(id);
        return req;
    }

    private static UsarLiderRequest descartando(List<Long> ids) {
        UsarLiderRequest req = new UsarLiderRequest();
        req.setDescartarIds(ids);
        return req;
    }

    // ==================== generales ====================

    @Nested
    @DisplayName("Reglas generales")
    class Generales {

        @Test
        @DisplayName("LS-00 mazo sin líder → 422")
        void sinLider() {
            Partida p = partidaCon(null);

            assertStatus(() -> service.procesarLider(p, J1, null), UNPROCESSABLE_ENTITY, "no leader assigned");
        }

        @ParameterizedTest(name = "LS-01 {0} no se puede activar a mano → 422")
        @EnumSource(value = HabilidadCarta.class, names = {"NINGUNA", "LIDER_DRAW_EXTRA", "LIDER_CANCEL_LEADER"})
        void sinHabilidadActiva(HabilidadCarta hab) {
            Partida p = partidaCon(hab);

            assertStatus(() -> service.procesarLider(p, J1, null), UNPROCESSABLE_ENTITY, "no active ability");
        }

        @Test
        @DisplayName("LS-03 usa el líder copiado a la partida aunque el mazo cambie después (DT-15)")
        void usaElLiderCopiado() {
            Partida p = partidaCon(LIDER_REVEAL_HAND);
            p.getMazoJugadorUno().setLider(null);

            assertThat(service.getLiderHabilidad(p, J1)).isEqualTo(LIDER_REVEAL_HAND);
        }

        @Test
        @DisplayName("LS-02 cuando actúa J2 se usa el líder del mazo de J2")
        void usaElLiderDeJ2() {
            Partida p = partidaCon(LIDER_CLEAR_WEATHER, LIDER_REVEAL_HAND);
            poner(p, J1, unidad("Mano J1", CUERPO_A_CUERPO, 3), MANO);

            service.procesarLider(p, J2, null);

            assertThat(service.getLiderHabilidad(p, J2)).isEqualTo(LIDER_REVEAL_HAND);
            assertThat(p.getCartasReveladasJ2()).isNotBlank();
            assertThat(p.getCartasReveladasJ1()).isNull();
        }
    }

    // ==================== clima ====================

    @Nested
    @DisplayName("LIDER_CLEAR_WEATHER")
    class LimpiarClima {

        @Test
        @DisplayName("LS-10 descarta los climas de ambos campos; las unidades quedan")
        void descartaClimas() {
            Partida p = partidaCon(LIDER_CLEAR_WEATHER);
            CartaPartida escarcha = enCampo(p, J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO);
            CartaPartida tormenta = enCampo(p, J2, tormentaSkellige(), null);
            CartaPartida unidad = enCampo(p, J2, unidad("Soldado", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO);

            service.procesarLider(p, J1, null);

            assertThat(List.of(escarcha, tormenta)).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(CEMENTERIO));
            assertThat(unidad.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-11 sin climas no hace nada ni falla")
        void sinClimas() {
            Partida p = partidaCon(LIDER_CLEAR_WEATHER);
            CartaPartida enMano = poner(p, J2, clima("Lluvia", DISTANCIA), MANO);

            assertThatCode(() -> service.procesarLider(p, J1, null)).doesNotThrowAnyException();
            assertThat(enMano.getZona()).isEqualTo(MANO);
        }
    }

    @Nested
    @DisplayName("LIDER_PICK_FOG / RAIN / FROST")
    class BuscarClima {

        static Stream<Arguments> picks() {
            return Stream.of(
                    arguments(LIDER_PICK_FOG, "Niebla espesa", ASEDIO),
                    arguments(LIDER_PICK_RAIN, "Lluvia acida", DISTANCIA),
                    arguments(LIDER_PICK_FROST, "Tormenta de escarcha", CUERPO_A_CUERPO));
        }

        @ParameterizedTest(name = "LS-20/21 {0} juega ''{1}'' del mazo en {2}")
        @MethodSource("picks")
        void juegaDelMazo(HabilidadCarta hab, String nombre, FilaCarta fila) {
            Partida p = partidaCon(hab);
            CartaPartida climaCarta = poner(p, J1, clima(nombre, fila), MAZO);

            service.procesarLider(p, J1, null);

            assertThat(climaCarta.getZona()).isEqualTo(CAMPO);
            assertThat(climaCarta.getFilaEnCampo()).isEqualTo(fila);
        }

        @Test
        @DisplayName("LS-22 la búsqueda por nombre ignora mayúsculas")
        void ignoraMayusculas() {
            Partida p = partidaCon(LIDER_PICK_FOG);
            CartaPartida niebla = poner(p, J1, clima("NIEBLA ESPESA", ASEDIO), MAZO);

            service.procesarLider(p, J1, null);

            assertThat(niebla.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-23 si la carta no está en el mazo (está en la mano) no hace nada")
        void noEstaEnElMazo() {
            Partida p = partidaCon(LIDER_PICK_FOG);
            CartaPartida enMano = poner(p, J1, clima("Niebla espesa", ASEDIO), MANO);

            assertThatCode(() -> service.procesarLider(p, J1, null)).doesNotThrowAnyException();
            assertThat(enMano.getZona()).isEqualTo(MANO);
        }

        @Test
        @DisplayName("LS-24 con dos copias en el mazo juega solo una")
        void soloUnaCopia() {
            Partida p = partidaCon(LIDER_PICK_FOG);
            CartaCatalogo niebla = clima("Niebla espesa", ASEDIO);
            List<CartaPartida> copias = mesa.llenarMazo(p, J1, niebla, 2);

            service.procesarLider(p, J1, null);

            assertThat(copias).filteredOn(c -> c.getZona() == CAMPO).hasSize(1);
            assertThat(copias).filteredOn(c -> c.getZona() == MAZO).hasSize(1);
        }

        @Test
        @DisplayName("LS-25 no toma la carta del mazo rival")
        void noTomaDelRival() {
            Partida p = partidaCon(LIDER_PICK_FOG);
            CartaPartida delRival = poner(p, J2, clima("Niebla espesa", ASEDIO), MAZO);

            service.procesarLider(p, J1, null);

            assertThat(delRival.getZona()).isEqualTo(MAZO);
        }
    }

    // ==================== cementerio ====================

    @Nested
    @DisplayName("LIDER_STEAL_GRAVEYARD")
    class RobarCementerio {

        private final Partida p = partidaCon(LIDER_STEAL_GRAVEYARD);

        @Test
        @DisplayName("LS-30 toma una carta del cementerio rival a la mano propia y cambia de dueño")
        void tomaDelRival() {
            CartaPartida caida = poner(p, J2, unidad("Caído", ASEDIO, 6), CEMENTERIO);

            service.procesarLider(p, J1, objetivo(caida.getId()));

            assertThat(caida.getZona()).isEqualTo(MANO);
            assertThat(caida.getJugadorId()).isEqualTo(J1);
        }

        @Test
        @DisplayName("LS-31 sin request o sin objetivo → 422")
        void sinObjetivo() {
            assertStatus(() -> service.procesarLider(p, J1, null), UNPROCESSABLE_ENTITY, "targetCartaPartidaId is required");
            assertStatus(() -> service.procesarLider(p, J1, new UsarLiderRequest()),
                    UNPROCESSABLE_ENTITY, "targetCartaPartidaId is required");
        }

        @Test
        @DisplayName("LS-32 una carta del cementerio propio → 422")
        void cartaPropia() {
            CartaPartida propia = poner(p, J1, unidad("Propia", ASEDIO, 6), CEMENTERIO);

            assertStatus(() -> service.procesarLider(p, J1, objetivo(propia.getId())),
                    UNPROCESSABLE_ENTITY, "does not belong to the target player");
        }

        @Test
        @DisplayName("LS-33 una carta de otra partida → 422")
        void otraPartida() {
            CartaPartida ajena = mesa.poner(partidaEnCurso(), J2, unidad("Ajena", ASEDIO, 6), CEMENTERIO, null);

            assertStatus(() -> service.procesarLider(p, J1, objetivo(ajena.getId())),
                    UNPROCESSABLE_ENTITY, "not in this match");
        }

        @Test
        @DisplayName("LS-34 una carta del rival que no está en el cementerio → 422")
        void noEstaEnCementerio() {
            CartaPartida enCampo = enCampo(p, J2, unidad("En campo", ASEDIO, 6), ASEDIO);

            assertStatus(() -> service.procesarLider(p, J1, objetivo(enCampo.getId())),
                    UNPROCESSABLE_ENTITY, "not in the graveyard");
            assertThat(enCampo.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-35 una carta inexistente → 404")
        void inexistente() {
            assertStatus(() -> service.procesarLider(p, J1, objetivo(999_999L)), NOT_FOUND, "Card not found");
        }
    }

    @Nested
    @DisplayName("LIDER_RESTORE_GRAVEYARD")
    class RecuperarCementerio {

        private final Partida p = partidaCon(LIDER_RESTORE_GRAVEYARD);

        @Test
        @DisplayName("LS-40 recupera una carta del cementerio propio a la mano")
        void recuperaPropia() {
            CartaPartida caida = poner(p, J1, unidad("Caído", ASEDIO, 6), CEMENTERIO);

            service.procesarLider(p, J1, objetivo(caida.getId()));

            assertThat(caida.getZona()).isEqualTo(MANO);
            assertThat(caida.getJugadorId()).isEqualTo(J1);
        }

        @Test
        @DisplayName("LS-41 una carta del cementerio rival → 422")
        void delRival() {
            CartaPartida delRival = poner(p, J2, unidad("Rival", ASEDIO, 6), CEMENTERIO);

            assertStatus(() -> service.procesarLider(p, J1, objetivo(delRival.getId())),
                    UNPROCESSABLE_ENTITY, "does not belong to the target player");
        }

        @Test
        @DisplayName("LS-42 sin objetivo → 422")
        void sinObjetivo() {
            assertStatus(() -> service.procesarLider(p, J1, null), UNPROCESSABLE_ENTITY, "targetCartaPartidaId is required");
        }
    }

    // ==================== descartar y robar ====================

    @Nested
    @DisplayName("LIDER_DISCARD_DRAW")
    class DescartarYRobar {

        private final Partida p = partidaCon(LIDER_DISCARD_DRAW);
        private final CartaPartida a = poner(p, J1, unidad("A", CUERPO_A_CUERPO, 1), MANO);
        private final CartaPartida b = poner(p, J1, unidad("B", CUERPO_A_CUERPO, 2), MANO);
        private final CartaPartida c = poner(p, J1, unidad("C", CUERPO_A_CUERPO, 3), MANO);

        @Test
        @DisplayName("LS-50 descarta exactamente 2 y roba 1 (la mano queda con una carta menos)")
        void descarta2Roba1() {
            mesa.llenarMazo(p, J1, unidad("Relleno", ASEDIO, 1), 2);

            service.procesarLider(p, J1, descartando(List.of(a.getId(), b.getId())));

            assertThat(a.getZona()).isEqualTo(CEMENTERIO);
            assertThat(b.getZona()).isEqualTo(CEMENTERIO);
            assertThat(mesa.en(J1, MANO)).hasSize(2).contains(c);
            assertThat(mesa.en(J1, MAZO)).hasSize(1);
        }

        static Stream<Arguments> listasInvalidas() {
            return Stream.of(
                    arguments("null", null),
                    arguments("vacía", List.of()),
                    arguments("1 id", List.of(1L)),
                    arguments("3 ids", List.of(1L, 2L, 3L)));
        }

        @ParameterizedTest(name = "LS-51 descartarIds {0} → 422")
        @MethodSource("listasInvalidas")
        void cantidadInvalida(String caso, List<Long> ids) {
            assertStatus(() -> service.procesarLider(p, J1, descartando(ids)), UNPROCESSABLE_ENTITY, "exactly 2");
        }

        @Test
        @DisplayName("LS-51b request null → 422")
        void requestNull() {
            assertStatus(() -> service.procesarLider(p, J1, null), UNPROCESSABLE_ENTITY, "exactly 2");
        }

        @Test
        @DisplayName("LS-52 un id que no está en la mano → 422 y no se mueve nada")
        void idFueraDeLaMano() {
            CartaPartida enMazo = poner(p, J1, unidad("En mazo", ASEDIO, 1), MAZO);

            assertStatus(() -> service.procesarLider(p, J1, descartando(List.of(a.getId(), enMazo.getId()))),
                    UNPROCESSABLE_ENTITY, "is not in your hand");
            assertThat(a.getZona()).isEqualTo(MANO);
            assertThat(enMazo.getZona()).isEqualTo(MAZO);
        }

        // Hoy el mismo id dos veces pasa la validación; la segunda llamada a usarInstantaneo
        // intenta CEMENTERIO → CEMENTERIO y lanza IllegalStateException (500 en la API).
        @Test
        @Tag("bug-conocido")
        @DisplayName("LS-53 el mismo id dos veces → 422")
        void idRepetido() {
            assertStatus(() -> service.procesarLider(p, J1, descartando(List.of(a.getId(), a.getId()))),
                    UNPROCESSABLE_ENTITY, "");
        }

        @Test
        @DisplayName("LS-54 con el mazo vacío descarta 2 y no roba")
        void mazoVacio() {
            service.procesarLider(p, J1, descartando(List.of(a.getId(), b.getId())));

            assertThat(mesa.en(J1, MANO)).containsExactly(c);
            assertThat(mesa.en(J1, CEMENTERIO)).containsExactlyInAnyOrder(a, b);
        }
    }

    // ==================== Scorch de líder ====================

    @Nested
    @DisplayName("LIDER_SCORCH_CAC / LIDER_SCORCH_RANGED")
    class ScorchDeLider {

        @Test
        @DisplayName("LS-60 SCORCH_CAC: fila CAC rival ≥ 10 → destruye la más fuerte; las propias quedan")
        void scorchCac() {
            Partida p = partidaCon(LIDER_SCORCH_CAC);
            CartaPartida seis = enCampo(p, J2, unidad("Seis", CUERPO_A_CUERPO, 6), CUERPO_A_CUERPO);
            CartaPartida cuatro = enCampo(p, J2, unidad("Cuatro", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO);
            CartaPartida propia = enCampo(p, J1, unidad("Propia", CUERPO_A_CUERPO, 9), CUERPO_A_CUERPO);

            service.procesarLider(p, J1, null);

            assertThat(seis.getZona()).isEqualTo(CEMENTERIO);
            assertThat(cuatro.getZona()).isEqualTo(CAMPO);
            assertThat(propia.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-61 SCORCH_RANGED actúa sobre DISTANCIA y no sobre CAC")
        void scorchRanged() {
            Partida p = partidaCon(LIDER_SCORCH_RANGED);
            CartaPartida dist = enCampo(p, J2, unidad("Arquero", DISTANCIA, 10), DISTANCIA);
            CartaPartida cac = enCampo(p, J2, unidad("Soldado", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

            service.procesarLider(p, J1, null);

            assertThat(dist.getZona()).isEqualTo(CEMENTERIO);
            assertThat(cac.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-62 fila rival < 10 → sin efecto")
        void bajoUmbral() {
            Partida p = partidaCon(LIDER_SCORCH_CAC);
            CartaPartida nueve = enCampo(p, J2, unidad("Nueve", CUERPO_A_CUERPO, 9), CUERPO_A_CUERPO);

            service.procesarLider(p, J1, null);

            assertThat(nueve.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-62b solo héroes en la fila → sin efecto")
        void soloHeroes() {
            Partida p = partidaCon(LIDER_SCORCH_CAC);
            CartaPartida heroe = enCampo(p, J2, heroe("Héroe", CUERPO_A_CUERPO, 12), CUERPO_A_CUERPO);

            service.procesarLider(p, J1, null);

            assertThat(heroe.getZona()).isEqualTo(CAMPO);
        }

        // procesarScorch (cartas) tiene el control maxFuerza <= 0; procesarScorchFila (líder) no.
        // Con héroe 10 + Señuelo (fuerza 0) en la fila, hoy destruye el Señuelo.
        @Test
        @Tag("bug-conocido")
        @DisplayName("LS-63 no destruye una carta de fuerza 0")
        void noDestruyeFuerzaCero() {
            Partida p = partidaCon(LIDER_SCORCH_CAC);
            enCampo(p, J2, heroe("Héroe", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);
            CartaPartida senuelo = enCampo(p, J2, especial("Señuelo", DECOY), CUERPO_A_CUERPO);

            service.procesarLider(p, J1, null);

            assertThat(senuelo.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-64 empate en la fuerza máxima → destruye todas las empatadas")
        void empate() {
            Partida p = partidaCon(LIDER_SCORCH_CAC);
            CartaPartida a = enCampo(p, J2, unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);
            CartaPartida b = enCampo(p, J2, unidad("B", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);

            service.procesarLider(p, J1, null);

            assertThat(List.of(a, b)).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(CEMENTERIO));
        }

        @Test
        @DisplayName("LS-65 el cuerno rival cuenta para el umbral: 3 + 3 con cuerno = 12")
        void cuernoCuenta() {
            Partida p = partidaCon(LIDER_SCORCH_CAC);
            CartaPartida a = enCampo(p, J2, unidad("A", CUERPO_A_CUERPO, 3), CUERPO_A_CUERPO);
            CartaPartida b = enCampo(p, J2, unidad("B", CUERPO_A_CUERPO, 3), CUERPO_A_CUERPO);
            CartaPartida cuerno = enCampo(p, J2, especial("Cuerno", CUERNO_DEL_COMANDANTE), CUERPO_A_CUERPO);
            cuerno.setEsSlotLateral(true);

            service.procesarLider(p, J1, null);

            assertThat(List.of(a, b)).allSatisfy(c -> assertThat(c.getZona()).isEqualTo(CEMENTERIO));
            assertThat(cuerno.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-66 si actúa J2, apunta a la fila de J1")
        void jugadoPorJ2() {
            Partida p = partidaCon(null, LIDER_SCORCH_CAC);
            CartaPartida deJ1 = enCampo(p, J1, unidad("De J1", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);
            CartaPartida deJ2 = enCampo(p, J2, unidad("De J2", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

            service.procesarLider(p, J2, null);

            assertThat(deJ1.getZona()).isEqualTo(CEMENTERIO);
            assertThat(deJ2.getZona()).isEqualTo(CAMPO);
        }
    }

    // ==================== revelar mano ====================

    @Nested
    @DisplayName("LIDER_REVEAL_HAND")
    class RevelarMano {

        private static List<Long> ids(String csv) {
            if (csv == null || csv.isBlank()) return List.of();
            return Arrays.stream(csv.split(",")).map(String::trim).map(Long::parseLong).toList();
        }

        @Test
        @DisplayName("LS-70 revela 3 cartas distintas de la mano rival (actor J1)")
        void revelaTres() {
            Partida p = partidaCon(LIDER_REVEAL_HAND);
            List<Long> manoRival = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                manoRival.add(poner(p, J2, unidad("R" + i, CUERPO_A_CUERPO, 1), MANO).getId());
            }
            poner(p, J1, unidad("Propia", CUERPO_A_CUERPO, 1), MANO);

            service.procesarLider(p, J1, null);

            List<Long> reveladas = ids(p.getCartasReveladasJ1());
            assertThat(reveladas).hasSize(3).doesNotHaveDuplicates();
            assertThat(manoRival).containsAll(reveladas);
        }

        @Test
        @DisplayName("LS-71 si el rival tiene 2 cartas, revela 2")
        void revelaDos() {
            Partida p = partidaCon(LIDER_REVEAL_HAND);
            poner(p, J2, unidad("R1", CUERPO_A_CUERPO, 1), MANO);
            poner(p, J2, unidad("R2", CUERPO_A_CUERPO, 1), MANO);

            service.procesarLider(p, J1, null);

            assertThat(ids(p.getCartasReveladasJ1())).hasSize(2);
        }

        @Test
        @DisplayName("LS-72 si el rival no tiene mano, guarda una cadena vacía")
        void sinMano() {
            Partida p = partidaCon(LIDER_REVEAL_HAND);

            service.procesarLider(p, J1, null);

            assertThat(p.getCartasReveladasJ1()).isEmpty();
        }

        @Test
        @DisplayName("LS-73 si actúa J2, se guarda en cartasReveladasJ2")
        void actorJ2() {
            Partida p = partidaCon(null, LIDER_REVEAL_HAND);
            CartaPartida deJ1 = poner(p, J1, unidad("De J1", CUERPO_A_CUERPO, 1), MANO);

            service.procesarLider(p, J2, null);

            assertThat(ids(p.getCartasReveladasJ2())).containsExactly(deJ1.getId());
            assertThat(p.getCartasReveladasJ1()).isNull();
        }
    }

    // ==================== barajar cementerios ====================

    @Nested
    @DisplayName("LIDER_SHUFFLE_GRAVEYARDS")
    class BarajarCementerios {

        @Test
        @DisplayName("LS-80 los cementerios de ambos vuelven al mazo de su propio dueño")
        void vuelvenAlMazo() {
            Partida p = partidaCon(LIDER_SHUFFLE_GRAVEYARDS);
            CartaPartida deJ1 = poner(p, J1, unidad("De J1", CUERPO_A_CUERPO, 3), CEMENTERIO);
            CartaPartida deJ2 = poner(p, J2, unidad("De J2", CUERPO_A_CUERPO, 3), CEMENTERIO);
            CartaPartida enCampo = enCampo(p, J2, unidad("En campo", ASEDIO, 3), ASEDIO);

            service.procesarLider(p, J1, null);

            assertThat(deJ1.getZona()).isEqualTo(MAZO);
            assertThat(deJ1.getJugadorId()).isEqualTo(J1);
            assertThat(deJ2.getZona()).isEqualTo(MAZO);
            assertThat(deJ2.getJugadorId()).isEqualTo(J2);
            assertThat(enCampo.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("LS-81 con los cementerios vacíos no hace nada ni falla")
        void vacios() {
            Partida p = partidaCon(LIDER_SHUFFLE_GRAVEYARDS);

            assertThatCode(() -> service.procesarLider(p, J1, null)).doesNotThrowAnyException();
        }
    }

    // ==================== pasivas ====================

    @ParameterizedTest(name = "LS-90 {0} (pasiva) no mueve cartas ni falla")
    @EnumSource(value = HabilidadCarta.class, names = {
            "LIDER_DOUBLE_CAC", "LIDER_DOUBLE_RANGED", "LIDER_DOUBLE_SIEGE", "LIDER_DOUBLE_SPIES", "LIDER_HALF_WEATHER"})
    void pasivas(HabilidadCarta hab) {
        Partida p = partidaCon(hab);
        CartaPartida enMano = poner(p, J1, unidad("Mano", CUERPO_A_CUERPO, 1), MANO);
        CartaPartida enCampo = enCampo(p, J2, unidad("Campo", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

        service.procesarLider(p, J1, null);

        assertThat(enMano.getZona()).isEqualTo(MANO);
        assertThat(enCampo.getZona()).isEqualTo(CAMPO);
        verify(mesa.repo, never()).save(any());
        verify(mesa.repo, never()).saveAll(any());
    }

    @Test
    @DisplayName("Cubren las 18 habilidades LIDER_* del enum")
    void cubrenTodasLasHabilidadesDeLider() {
        long lideres = Arrays.stream(HabilidadCarta.values()).filter(h -> h.name().startsWith("LIDER_")).count();

        assertThat(lideres).isEqualTo(18);
    }
}
