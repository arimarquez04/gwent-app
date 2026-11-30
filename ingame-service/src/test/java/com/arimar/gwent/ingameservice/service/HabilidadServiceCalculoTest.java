package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.CartaPartida;
import com.arimar.gwent.ingameservice.entity.Partida;
import com.arimar.gwent.ingameservice.repository.CartaPartidaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.arimar.gwent.ingameservice.domain.enums.FilaCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.ZonaCarta.CAMPO;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Plan de tests de partidas, §5.2 (HC-01 a HC-47).
 *
 * <p>Los métodos de cálculo de {@link HabilidadService} solo reciben listas y devuelven números:
 * no tocan el repositorio (se verifica al final) y no necesitan stubs.
 */
@DisplayName("HabilidadService — cálculos de fuerza y clima")
class HabilidadServiceCalculoTest {

    private final CartaPartidaRepository repo = mock(CartaPartidaRepository.class);
    private final HabilidadService service =
            new HabilidadService(repo, new CartaPartidaStateMachine(), new Random(42));

    private final Partida partida = partidaEnCurso();
    private static final Set<FilaCarta> SIN_CLIMA = Set.of();

    // ==================== helpers ====================

    private CartaPartida enCampo(UUID jugador, CartaCatalogo catalogo, FilaCarta fila) {
        return carta(partida, jugador, catalogo, CAMPO, fila);
    }

    private CartaPartida enCampo(CartaCatalogo catalogo, FilaCarta fila) {
        return enCampo(J1, catalogo, fila);
    }

    private CartaPartida cuernoEnSlot(FilaCarta fila) {
        CartaPartida cuerno = enCampo(especial("Cuerno del Comandante", CUERNO_DEL_COMANDANTE), fila);
        cuerno.setEsSlotLateral(true);
        return cuerno;
    }

    /** Fuerza total sin efectos de líder. */
    private int total(List<CartaPartida> campo, Set<FilaCarta> clima) {
        return service.calcularFuerzaTotal(campo, clima, NINGUNA, false, false);
    }

    private static CartaCatalogo unidadCon(String nombre, FilaCarta fila, int fuerza, HabilidadCarta h) {
        return conHabilidad(unidad(nombre, fila, fuerza), h);
    }

    // ==================== resolverClimaActivo ====================

    @Nested
    @DisplayName("resolverClimaActivo")
    class ResolverClima {

        @Test
        @DisplayName("HC-01 sin cartas de clima → vacío")
        void sinClima() {
            List<CartaPartida> campo = List.of(enCampo(unidad("Soldado", CUERPO_A_CUERPO, 4), CUERPO_A_CUERPO));

            assertThat(service.resolverClimaActivo(campo, List.of())).isEmpty();
        }

        @Test
        @DisplayName("HC-02 un clima en un solo campo activa su fila para ambos")
        void climaEnUnCampo() {
            List<CartaPartida> campoJ1 = List.of(enCampo(J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO));

            assertThat(service.resolverClimaActivo(campoJ1, List.of())).containsExactly(CUERPO_A_CUERPO);
            assertThat(service.resolverClimaActivo(List.of(), campoJ1)).containsExactly(CUERPO_A_CUERPO);
        }

        @Test
        @DisplayName("HC-03 climas distintos en cada campo se combinan")
        void climasCombinados() {
            List<CartaPartida> campoJ1 = List.of(enCampo(J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO));
            List<CartaPartida> campoJ2 = List.of(enCampo(J2, clima("Niebla", ASEDIO), ASEDIO));

            assertThat(service.resolverClimaActivo(campoJ1, campoJ2)).containsExactlyInAnyOrder(CUERPO_A_CUERPO, ASEDIO);
        }

        @Test
        @DisplayName("HC-04 dos climas iguales no duplican la fila")
        void climasIguales() {
            List<CartaPartida> campoJ1 = List.of(enCampo(J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO));
            List<CartaPartida> campoJ2 = List.of(enCampo(J2, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO));

            assertThat(service.resolverClimaActivo(campoJ1, campoJ2)).containsExactly(CUERPO_A_CUERPO);
        }

        @Test
        @DisplayName("HC-05 Tormenta de Skellige (sin fila) activa DISTANCIA y ASEDIO")
        void tormentaActivaDosFilas() {
            List<CartaPartida> campoJ1 = List.of(enCampo(J1, tormentaSkellige(), null));

            assertThat(service.resolverClimaActivo(campoJ1, List.of())).containsExactlyInAnyOrder(DISTANCIA, ASEDIO);
        }

        @Test
        @DisplayName("HC-06 un clima sin fila que no es Tormenta no activa nada")
        void climaSinFila() {
            List<CartaPartida> campoJ1 = List.of(enCampo(J1, clima("Clima raro", null), null));

            assertThat(service.resolverClimaActivo(campoJ1, List.of())).isEmpty();
        }
    }

    // ==================== calcularFuerzaTotal / calcularFilaPublica ====================

    @Nested
    @DisplayName("Fuerza base, héroes y clima")
    class BaseYClima {

        @Test
        @DisplayName("HC-10 campo vacío → 0")
        void campoVacio() {
            assertThat(total(List.of(), SIN_CLIMA)).isZero();
        }

        @Test
        @DisplayName("HC-11 suma simple 5 + 3 = 8")
        void sumaSimple() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO),
                    enCampo(unidad("B", CUERPO_A_CUERPO, 3), CUERPO_A_CUERPO));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(8);
        }

        @Test
        @DisplayName("HC-12 una carta sin fuerza en la fila (Señuelo) suma 0 sin NPE")
        void cartaSinFuerza() {
            List<CartaPartida> campo = List.of(
                    enCampo(especial("Señuelo", DECOY), CUERPO_A_CUERPO),
                    enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(5);
        }

        @Test
        @DisplayName("HC-13 con clima: héroe 10 inmune + unidad 5 que vale 1 = 11")
        void heroeInmuneAlClima() {
            List<CartaPartida> campo = List.of(
                    enCampo(heroe("Geralt", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO),
                    enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO));

            assertThat(total(campo, Set.of(CUERPO_A_CUERPO))).isEqualTo(11);
        }

        @Test
        @DisplayName("HC-14 clima + LIDER_HALF_WEATHER usado: ceil(5/2) + ceil(4/2) = 5")
        void medioClima() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidad("A", DISTANCIA, 5), DISTANCIA),
                    enCampo(unidad("B", DISTANCIA, 4), DISTANCIA));

            int fuerza = service.calcularFuerzaTotal(campo, Set.of(DISTANCIA), LIDER_HALF_WEATHER, true, false);

            assertThat(fuerza).isEqualTo(5);
        }

        @Test
        @DisplayName("HC-14b LIDER_HALF_WEATHER no afecta a los héroes")
        void medioClimaNoAfectaHeroes() {
            List<CartaPartida> campo = List.of(enCampo(heroe("Héroe", DISTANCIA, 9), DISTANCIA));

            int fuerza = service.calcularFuerzaTotal(campo, Set.of(DISTANCIA), LIDER_HALF_WEATHER, true, false);

            assertThat(fuerza).isEqualTo(9);
        }

        @Test
        @DisplayName("HC-23 el clima de una fila no afecta a las otras")
        void climaSoloEnSuFila() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO),
                    enCampo(unidad("B", ASEDIO, 6), ASEDIO));

            assertThat(total(campo, Set.of(CUERPO_A_CUERPO))).isEqualTo(1 + 6);
        }
    }

    @Nested
    @DisplayName("Cuerno del Comandante y doble del líder")
    class CuernoYDoble {

        @Test
        @DisplayName("HC-15 el cuerno dobla solo a los no héroes: 10 + 5×2 = 20")
        void cuernoNoDoblaHeroes() {
            List<CartaPartida> campo = List.of(
                    enCampo(heroe("Geralt", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO),
                    enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO),
                    cuernoEnSlot(CUERPO_A_CUERPO));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(20);
        }

        @Test
        @DisplayName("HC-16 cuerno + clima: no se aplica el factor, la unidad vale 1")
        void cuernoConClima() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO),
                    cuernoEnSlot(CUERPO_A_CUERPO));

            assertThat(total(campo, Set.of(CUERPO_A_CUERPO))).isEqualTo(1);
        }

        @Test
        @DisplayName("HC-17 cuerno + LIDER_DOUBLE_CAC usado se acumulan: 5 × 4 = 20")
        void cuernoYLiderSeAcumulan() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO),
                    cuernoEnSlot(CUERPO_A_CUERPO));

            int fuerza = service.calcularFuerzaTotal(campo, SIN_CLIMA, LIDER_DOUBLE_CAC, true, false);

            assertThat(fuerza).isEqualTo(20);
        }

        @Test
        @DisplayName("HC-29 un líder pasivo sin usar no tiene efecto")
        void liderSinUsar() {
            List<CartaPartida> campo = List.of(enCampo(unidad("A", ASEDIO, 5), ASEDIO));

            int fuerza = service.calcularFuerzaTotal(campo, SIN_CLIMA, LIDER_DOUBLE_SIEGE, false, false);

            assertThat(fuerza).isEqualTo(5);
        }

        @Test
        @DisplayName("HC-30 LIDER_DOUBLE_SIEGE usado dobla solo ASEDIO: 5×2 + 5 = 15")
        void dobleSoloEnSuFila() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidad("A", ASEDIO, 5), ASEDIO),
                    enCampo(unidad("B", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO));

            int fuerza = service.calcularFuerzaTotal(campo, SIN_CLIMA, LIDER_DOUBLE_SIEGE, true, false);

            assertThat(fuerza).isEqualTo(15);
        }

        @Test
        @DisplayName("HC-30b LIDER_DOUBLE_RANGED usado dobla solo DISTANCIA")
        void dobleDistancia() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidad("A", DISTANCIA, 4), DISTANCIA),
                    enCampo(unidad("B", ASEDIO, 4), ASEDIO));

            int fuerza = service.calcularFuerzaTotal(campo, SIN_CLIMA, LIDER_DOUBLE_RANGED, true, false);

            assertThat(fuerza).isEqualTo(8 + 4);
        }

        @Test
        @DisplayName("HC-32 tieneHorn: cuerno en otra fila → false")
        void tieneHornOtraFila() {
            List<CartaPartida> campo = List.of(cuernoEnSlot(DISTANCIA));

            assertThat(service.tieneHorn(campo, DISTANCIA)).isTrue();
            assertThat(service.tieneHorn(campo, ASEDIO)).isFalse();
        }
    }

    @Nested
    @DisplayName("Enlace, vínculo y moral")
    class EnlaceYMoral {

        @Test
        @DisplayName("HC-18 3 copias de 4 con ENLACE_APRETADO: 3 × (4×3) = 36")
        void enlaceTresCopias() {
            CartaCatalogo cat = unidadCon("Infantería", CUERPO_A_CUERPO, 4, ENLACE_APRETADO);
            List<CartaPartida> campo = List.of(
                    enCampo(cat, CUERPO_A_CUERPO), enCampo(cat, CUERPO_A_CUERPO), enCampo(cat, CUERPO_A_CUERPO));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(36);
        }

        @Test
        @DisplayName("HC-19 2 copias de 3 con VINCULO_ESTRECHO + otra unidad de 2: 2×(3×2) + 2 = 14")
        void vinculoDosCopias() {
            CartaCatalogo cat = unidadCon("Hermanos", DISTANCIA, 3, VINCULO_ESTRECHO);
            List<CartaPartida> campo = List.of(
                    enCampo(cat, DISTANCIA), enCampo(cat, DISTANCIA),
                    enCampo(unidad("Otra", DISTANCIA, 2), DISTANCIA));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(14);
        }

        @Test
        @DisplayName("HC-19b el enlace solo cuenta copias de la misma fila")
        void enlaceSoloMismaFila() {
            CartaCatalogo cat = unidadCon("Infantería", AGIL, 4, ENLACE_APRETADO);
            List<CartaPartida> campo = List.of(enCampo(cat, CUERPO_A_CUERPO), enCampo(cat, DISTANCIA));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(4 + 4);
        }

        @Test
        @DisplayName("HC-20 enlace + clima: el clima gana, cada copia vale 1")
        void enlaceConClima() {
            CartaCatalogo cat = unidadCon("Infantería", CUERPO_A_CUERPO, 4, ENLACE_APRETADO);
            List<CartaPartida> campo = List.of(
                    enCampo(cat, CUERPO_A_CUERPO), enCampo(cat, CUERPO_A_CUERPO), enCampo(cat, CUERPO_A_CUERPO));

            assertThat(total(campo, Set.of(CUERPO_A_CUERPO))).isEqualTo(3);
        }

        @Test
        @DisplayName("HC-21 una MORAL de 3 + dos unidades de 2: 3 + 3 + 3 = 9 (no se suma a sí misma)")
        void moralNoSeSumaASiMisma() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidadCon("Comandante", ASEDIO, 3, REFUERZO_MORAL), ASEDIO),
                    enCampo(unidad("A", ASEDIO, 2), ASEDIO),
                    enCampo(unidad("B", ASEDIO, 2), ASEDIO));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(9);
        }

        @Test
        @DisplayName("HC-22 dos MORAL de 1 se dan +1 mutuamente: 2 + 2 = 4")
        void dosMorales() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidadCon("M1", ASEDIO, 1, REFUERZO_MORAL), ASEDIO),
                    enCampo(unidadCon("M2", ASEDIO, 1, REFUERZO_MORAL), ASEDIO));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(4);
        }

        @Test
        @DisplayName("HC-23b la MORAL no cruza de fila")
        void moralNoCruzaDeFila() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidadCon("Comandante", CUERPO_A_CUERPO, 1, REFUERZO_MORAL), CUERPO_A_CUERPO),
                    enCampo(unidad("A", DISTANCIA, 5), DISTANCIA));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(1 + 5);
        }

        @Test
        @DisplayName("HC-24 la MORAL no afecta a los héroes: 10 + 1 = 11")
        void moralNoAfectaHeroes() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidadCon("Comandante", CUERPO_A_CUERPO, 1, REFUERZO_MORAL), CUERPO_A_CUERPO),
                    enCampo(heroe("Geralt", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO));

            assertThat(total(campo, SIN_CLIMA)).isEqualTo(11);
        }
    }

    @Nested
    @DisplayName("Berserker y espías")
    class BerserkerYEspias {

        @Test
        @DisplayName("HC-25 berserker transformado usa fuerzaTransformada")
        void berserkerTransformado() {
            CartaPartida b = enCampo(berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);
            b.setTransformado(true);

            assertThat(total(List.of(b), SIN_CLIMA)).isEqualTo(14);
        }

        @Test
        @DisplayName("HC-25b berserker sin transformar usa la fuerza base")
        void berserkerSinTransformar() {
            CartaPartida b = enCampo(berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);

            assertThat(total(List.of(b), SIN_CLIMA)).isEqualTo(4);
        }

        @Test
        @DisplayName("HC-26 transformado sin fuerzaTransformada → fuerza base")
        void transformadoSinValor() {
            CartaPartida b = enCampo(berserker("Berserker", CUERPO_A_CUERPO, 4, null), CUERPO_A_CUERPO);
            b.setTransformado(true);

            assertThat(total(List.of(b), SIN_CLIMA)).isEqualTo(4);
        }

        @Test
        @DisplayName("HC-27 espía de 4 con LIDER_DOUBLE_SPIES → 8")
        void espiaDoble() {
            List<CartaPartida> campo = List.of(enCampo(unidadCon("Espía", ASEDIO, 4, ESPIA), ASEDIO));

            assertThat(service.calcularFuerzaTotal(campo, SIN_CLIMA, NINGUNA, false, true)).isEqualTo(8);
        }

        @Test
        @DisplayName("HC-28 espía doble + cuerno → 16")
        void espiaDobleConCuerno() {
            List<CartaPartida> campo = List.of(
                    enCampo(unidadCon("Espía", ASEDIO, 4, ESPIA), ASEDIO),
                    cuernoEnSlot(ASEDIO));

            assertThat(service.calcularFuerzaTotal(campo, SIN_CLIMA, NINGUNA, false, true)).isEqualTo(16);
        }

        @Test
        @DisplayName("HC-28b espía doble bajo clima → 1")
        void espiaDobleConClima() {
            List<CartaPartida> campo = List.of(enCampo(unidadCon("Espía", ASEDIO, 4, ESPIA), ASEDIO));

            assertThat(service.calcularFuerzaTotal(campo, Set.of(ASEDIO), NINGUNA, false, true)).isEqualTo(1);
        }

        // Documenta el comportamiento que causa PS-D08: calcularFilaPublica (usada para armar el tablero
        // del DTO) siempre pasa liderDobleEspias = false, así que nunca dobla espías.
        @Test
        @DisplayName("HC-33 calcularFilaPublica no aplica el doble de espías (base de PS-D08)")
        void filaPublicaNoDoblaEspias() {
            List<CartaPartida> fila = List.of(enCampo(unidadCon("Espía", ASEDIO, 4, ESPIA), ASEDIO));

            assertThat(service.calcularFilaPublica(fila, SIN_CLIMA, ASEDIO, false, false, false)).isEqualTo(4);
        }
    }

    @Nested
    @DisplayName("filtrarFilaUnidades")
    class FiltrarFila {

        @Test
        @DisplayName("HC-31 excluye cartas de clima y de slot lateral; incluye especiales en la fila")
        void excluyeClimaYSlot() {
            CartaPartida unidad = enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);
            CartaPartida senuelo = enCampo(especial("Señuelo", DECOY), CUERPO_A_CUERPO);
            CartaPartida climaCarta = enCampo(clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO);
            CartaPartida cuerno = cuernoEnSlot(CUERPO_A_CUERPO);
            CartaPartida otraFila = enCampo(unidad("B", DISTANCIA, 3), DISTANCIA);

            List<CartaPartida> fila = service.filtrarFilaUnidades(
                    List.of(unidad, senuelo, climaCarta, cuerno, otraFila), CUERPO_A_CUERPO);

            assertThat(fila).containsExactly(unidad, senuelo);
        }
    }

    // ==================== fuerzaEfectivaParaScorch ====================

    @Nested
    @DisplayName("fuerzaEfectivaParaScorch")
    class FuerzaParaScorch {

        @Test
        @DisplayName("HC-40 unidad de 6 sin modificadores → 6")
        void sinModificadores() {
            CartaPartida cp = enCampo(unidad("A", CUERPO_A_CUERPO, 6), CUERPO_A_CUERPO);

            assertThat(service.fuerzaEfectivaParaScorch(cp, List.of(cp), List.of(), SIN_CLIMA)).isEqualTo(6);
        }

        @Test
        @DisplayName("HC-41 unidad de 6 bajo clima → 1")
        void conClima() {
            CartaPartida cp = enCampo(unidad("A", CUERPO_A_CUERPO, 6), CUERPO_A_CUERPO);

            assertThat(service.fuerzaEfectivaParaScorch(cp, List.of(cp), List.of(), Set.of(CUERPO_A_CUERPO)))
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("HC-42 héroe de 10 bajo clima → 10")
        void heroeConClima() {
            CartaPartida cp = enCampo(heroe("Geralt", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

            assertThat(service.fuerzaEfectivaParaScorch(cp, List.of(cp), List.of(), Set.of(CUERPO_A_CUERPO)))
                    .isEqualTo(10);
        }

        @Test
        @DisplayName("HC-43 ENLACE ×2 de 4 → 8")
        void conEnlace() {
            CartaCatalogo cat = unidadCon("Infantería", CUERPO_A_CUERPO, 4, ENLACE_APRETADO);
            CartaPartida a = enCampo(cat, CUERPO_A_CUERPO);
            CartaPartida b = enCampo(cat, CUERPO_A_CUERPO);

            assertThat(service.fuerzaEfectivaParaScorch(a, List.of(a, b), List.of(), SIN_CLIMA)).isEqualTo(8);
        }

        @Test
        @DisplayName("HC-44 la MORAL se cuenta en la fila del dueño (J2), no en la de J1")
        void moralDelDueno() {
            CartaPartida moralJ1a = enCampo(J1, unidadCon("M-J1a", ASEDIO, 1, REFUERZO_MORAL), ASEDIO);
            CartaPartida moralJ1b = enCampo(J1, unidadCon("M-J1b", ASEDIO, 1, REFUERZO_MORAL), ASEDIO);
            CartaPartida moralJ2 = enCampo(J2, unidadCon("M-J2", ASEDIO, 1, REFUERZO_MORAL), ASEDIO);
            CartaPartida objetivo = enCampo(J2, unidad("Objetivo", ASEDIO, 5), ASEDIO);

            int fuerza = service.fuerzaEfectivaParaScorch(objetivo,
                    List.of(moralJ1a, moralJ1b), List.of(moralJ2, objetivo), SIN_CLIMA);

            assertThat(fuerza).isEqualTo(5 + 1);
        }

        @Test
        @DisplayName("HC-45 con el campo de J1 vacío, una carta de J2 usa la fila de J2")
        void campoJ1Vacio() {
            CartaPartida moralJ2 = enCampo(J2, unidadCon("M-J2", ASEDIO, 1, REFUERZO_MORAL), ASEDIO);
            CartaPartida objetivo = enCampo(J2, unidad("Objetivo", ASEDIO, 5), ASEDIO);

            int fuerza = service.fuerzaEfectivaParaScorch(objetivo, List.of(), List.of(moralJ2, objetivo), SIN_CLIMA);

            assertThat(fuerza).isEqualTo(6);
        }

        @Test
        @DisplayName("HC-46 carta sin fuerza → 0")
        void sinFuerza() {
            CartaPartida cp = enCampo(especial("Señuelo", DECOY), CUERPO_A_CUERPO);

            assertThat(service.fuerzaEfectivaParaScorch(cp, List.of(cp), List.of(), SIN_CLIMA)).isZero();
        }

        // Documenta el comportamiento actual: la fuerza individual para elegir el objetivo del Scorch
        // no incluye el cuerno (sí lo incluye el umbral de 10 de SCORCH_FILA). Confirmar contra AbilityRules.md.
        @Test
        @DisplayName("HC-47 no incluye el bonus del cuerno de su fila")
        void noIncluyeCuerno() {
            CartaPartida cp = enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);
            CartaPartida cuerno = cuernoEnSlot(CUERPO_A_CUERPO);

            assertThat(service.fuerzaEfectivaParaScorch(cp, List.of(cp, cuerno), List.of(), SIN_CLIMA)).isEqualTo(5);
        }
    }

    @Test
    @DisplayName("Los métodos de cálculo no tocan el repositorio")
    void noTocanElRepositorio() {
        List<CartaPartida> campo = List.of(enCampo(unidad("A", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO));

        service.resolverClimaActivo(campo, campo);
        service.calcularFuerzaTotal(campo, SIN_CLIMA, LIDER_DOUBLE_CAC, true, true);
        service.fuerzaEfectivaParaScorch(campo.get(0), campo, List.of(), SIN_CLIMA);

        verifyNoInteractions(repo);
    }
}
