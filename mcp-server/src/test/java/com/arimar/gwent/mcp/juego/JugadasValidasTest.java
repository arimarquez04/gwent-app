package com.arimar.gwent.mcp.juego;

import com.arimar.gwent.mcp.bff.dto.Dto.CartaPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.JugarCarta;
import com.arimar.gwent.mcp.bff.dto.Dto.Partida;
import com.arimar.gwent.mcp.bff.dto.Dto.UsarLider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.arimar.gwent.mcp.juego.Mesa.carta;
import static com.arimar.gwent.mcp.juego.Mesa.unidad;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("JugadasValidas: qué puede hacer Claude y con qué parámetros")
class JugadasValidasTest {

    private static final CartaPartida ESCUDERO = unidad(501, "Escudero", "CUERPO_A_CUERPO");
    private static final CartaPartida BATIDOR = unidad(812, "Batidor", "AGIL");
    private static final CartaPartida SENUELO = carta(820, "Señuelo", "ESPECIAL", null, null, "DECOY", false);
    private static final CartaPartida CUERNO = carta(830, "Cuerno de guerra", "ESPECIAL", null, null, "CUERNO_DEL_COMANDANTE", false);
    private static final CartaPartida MEDICO = carta(840, "Cirujano", "UNIDAD", "ASEDIO", 5, "MEDICO", false);
    private static final CartaPartida LLUVIA = carta(850, "Lluvia acida", "CLIMA", "DISTANCIA", null, "NINGUNA", false);
    private static final CartaPartida HEROE = carta(860, "Capitana", "UNIDAD", "CUERPO_A_CUERPO", 10, "NINGUNA", true);

    @Nested
    @DisplayName("Cuándo se puede actuar")
    class Turno {

        @Test
        void mulliganPendiente() {
            Partida p = Mesa.nueva().mulliganPendiente().mano(ESCUDERO).partida();

            assertThat(JugadasValidas.describir(p)).contains("mulligan cartaIds=[hasta 2 ids de tu mano]");
            assertThat(JugadasValidas.leToca(p)).isTrue();
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 501, null, null, null, null)).hasMessageContaining("Primero tenés que hacer el mulligan");
        }

        @Test
        void turnoDelRival() {
            Partida p = Mesa.nueva().mano(ESCUDERO).partida();

            assertThat(JugadasValidas.describir(p)).contains("esperar_turno");
            assertThat(JugadasValidas.leToca(p)).isFalse();
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 501, null, null, null, null)).hasMessageContaining("No es tu turno");
        }

        @Test
        void yaPase() {
            Partida p = Mesa.nueva().miTurno().yoPase().mano(ESCUDERO).partida();

            assertThat(JugadasValidas.leToca(p)).isFalse();
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 501, null, null, null, null)).hasMessageContaining("Ya pasaste");
        }

        @Test
        void terminadaNoOfreceNada() {
            Partida p = Mesa.nueva().estado("TERMINADA").partida();

            assertThat(JugadasValidas.describir(p)).isEmpty();
            assertThat(JugadasValidas.leToca(p)).as("esperar_turno no tiene que quedarse esperando").isTrue();
        }

        @Test
        void pasarSiempreEstaYAvisaSiElRivalPaso() {
            assertThat(JugadasValidas.describir(Mesa.nueva().miTurno().rivalPaso().mano(ESCUDERO).partida()))
                    .contains("pasar_ronda").contains("el rival ya pasó");
        }
    }

    @Nested
    @DisplayName("Unidades")
    class Unidades {

        @Test
        void unidadComunUsaLaFilaDeLaCarta() {
            Partida p = Mesa.nueva().miTurno().mano(ESCUDERO).partida();

            assertThat(JugadasValidas.describir(p)).contains("jugar_carta cartaId=501 — Escudero 5 (va a cuerpo a cuerpo)");
            assertThat(JugadasValidas.jugarCarta(p, 501, null, null, null, null))
                    .isEqualTo(new JugarCarta(501, "CUERPO_A_CUERPO", null, null, null));
        }

        @Test
        void agilPideFilaYAceptaComoLaEscribaClaude() {
            Partida p = Mesa.nueva().miTurno().mano(BATIDOR).partida();

            assertThat(JugadasValidas.describir(p)).contains("jugar_carta cartaId=812 fila=CUERPO_A_CUERPO|DISTANCIA");
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 812, null, null, null, null)).hasMessageContaining("es ágil");
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 812, "asedio", null, null, null)).hasMessageContaining("es ágil");
            assertThat(JugadasValidas.jugarCarta(p, 812, "distancia", null, null, null).fila()).isEqualTo("DISTANCIA");
        }

        @Test
        void cartaQueNoEstaEnLaManoListaLaMano() {
            Partida p = Mesa.nueva().miTurno().mano(ESCUDERO).partida();

            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 999, null, null, null, null))
                    .hasMessageContaining("no está en tu mano").hasMessageContaining("Escudero [id 501]");
        }

        @Test
        void medicoRevivePeroNoHeroes() {
            CartaPartida caido = unidad(494, "Infante", "CUERPO_A_CUERPO");
            Partida p = Mesa.nueva().miTurno().mano(MEDICO).cementerio(caido, HEROE).partida();

            assertThat(JugadasValidas.describir(p)).contains("[opcional reviveId=494]").doesNotContain("reviveId=494|860");
            assertThat(JugadasValidas.jugarCarta(p, 840, null, null, 494L, null))
                    .isEqualTo(new JugarCarta(840, "ASEDIO", 494L, "CUERPO_A_CUERPO", null));
            assertThat(JugadasValidas.jugarCarta(p, 840, null, null, null, null).reviveCartaId()).as("revivir es opcional").isNull();
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 840, null, null, 860L, null)).hasMessageContaining("No se puede revivir 860");
        }

        @Test
        void medicoQueReviveUnAgilPideReviveFila() {
            Partida p = Mesa.nueva().miTurno().mano(MEDICO).cementerio(BATIDOR).partida();

            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 840, null, null, 812L, null)).hasMessageContaining("reviveFila");
            assertThat(JugadasValidas.jugarCarta(p, 840, null, null, 812L, "cuerpo a cuerpo").reviveFila()).isEqualTo("CUERPO_A_CUERPO");
        }

        @Test
        void soloElMedicoRevive() {
            Partida p = Mesa.nueva().miTurno().mano(ESCUDERO).cementerio(BATIDOR).partida();

            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 501, null, null, 812L, null)).hasMessageContaining("no es médico");
        }
    }

    @Nested
    @DisplayName("Especiales y clima")
    class Especiales {

        @Test
        void climaSinParametros() {
            Partida p = Mesa.nueva().miTurno().mano(LLUVIA).partida();

            assertThat(JugadasValidas.jugarCarta(p, 850, null, null, null, null)).isEqualTo(new JugarCarta(850, null, null, null, null));
        }

        @Test
        void senueloSinUnidadesEnElCampoNoSePuedeJugar() {
            Partida p = Mesa.nueva().miTurno().mano(SENUELO).enCuerpoACuerpo(HEROE).partida();

            assertThat(JugadasValidas.describir(p)).contains("No se pueden jugar ahora: Señuelo [id 820]: no tenés unidades no héroe");
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 820, null, 860L, null, null)).hasMessageContaining("no tenés ninguna");
        }

        @Test
        void senueloPideUnObjetivoValido() {
            Partida p = Mesa.nueva().miTurno().mano(SENUELO).enCuerpoACuerpo(ESCUDERO, HEROE).partida();

            assertThat(JugadasValidas.describir(p)).contains("jugar_carta cartaId=820 objetivoId=501");
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 820, null, 860L, null, null)).hasMessageContaining("Escudero [id 501]");
            assertThat(JugadasValidas.jugarCarta(p, 820, null, 501L, null, null)).isEqualTo(new JugarCarta(820, null, null, null, 501L));
        }

        @Test
        void cuernoOfreceLasFilasConElLateralLibre() {
            Partida p = Mesa.nueva().miTurno().mano(CUERNO).lateralOcupado(0).partida();

            assertThat(JugadasValidas.describir(p)).contains("jugar_carta cartaId=830 fila=DISTANCIA|ASEDIO");
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 830, null, null, null, null)).hasMessageContaining("DISTANCIA, ASEDIO");
            assertThatThrownBy(() -> JugadasValidas.jugarCarta(p, 830, "cuerpo a cuerpo", null, null, null)).hasMessageContaining("DISTANCIA, ASEDIO");
            assertThat(JugadasValidas.jugarCarta(p, 830, "asedio", null, null, null).fila()).isEqualTo("ASEDIO");
        }

        @Test
        void cuernoConUnaSolaFilaLibreLaUsaSola() {
            Partida p = Mesa.nueva().miTurno().mano(CUERNO).lateralOcupado(0).lateralOcupado(2).partida();

            assertThat(JugadasValidas.jugarCarta(p, 830, null, null, null, null).fila()).isEqualTo("DISTANCIA");
        }

        @Test
        void cuernoSinLateralLibreNoSePuedeJugar() {
            Partida p = Mesa.nueva().miTurno().mano(CUERNO).lateralOcupado(0).lateralOcupado(1).lateralOcupado(2).partida();

            assertThat(JugadasValidas.describir(p)).contains("Cuerno de guerra [id 830]: las tres filas ya tienen ocupado el espacio lateral");
        }
    }

    @Nested
    @DisplayName("Líder")
    class Lider {

        @Test
        void liderSinParametros() {
            Partida p = Mesa.nueva().miTurno().mano(ESCUDERO).lider("LIDER_DOUBLE_SIEGE").partida();

            assertThat(JugadasValidas.describir(p)).contains("usar_lider — Líder (duplica tu asedio");
            assertThat(JugadasValidas.usarLider(p, null, null)).isEqualTo(new UsarLider(null, null));
        }

        @Test
        void robarDelCementerioRivalPideObjetivo() {
            CartaPartida caido = unidad(470, "Carroñero", "CUERPO_A_CUERPO");
            Partida p = Mesa.nueva().miTurno().mano(ESCUDERO).lider("LIDER_STEAL_GRAVEYARD").cementerioRival(caido).partida();

            assertThat(JugadasValidas.describir(p)).contains("usar_lider objetivoId=470");
            assertThatThrownBy(() -> JugadasValidas.usarLider(p, null, null)).hasMessageContaining("Carroñero [id 470]");
            assertThat(JugadasValidas.usarLider(p, 470L, null).targetCartaPartidaId()).isEqualTo(470L);
        }

        @Test
        void descartarPideDosCartasDeLaMano() {
            Partida p = Mesa.nueva().miTurno().mano(ESCUDERO, BATIDOR, LLUVIA).lider("LIDER_DISCARD_DRAW").partida();

            assertThatThrownBy(() -> JugadasValidas.usarLider(p, null, List.of(501L))).hasMessageContaining("exactamente 2");
            assertThatThrownBy(() -> JugadasValidas.usarLider(p, null, List.of(501L, 999L))).hasMessageContaining("exactamente 2");
            assertThat(JugadasValidas.usarLider(p, null, List.of(501L, 812L)).descartarIds()).containsExactly(501L, 812L);
        }

        @Test
        void automaticoOUsadoNoSeOfrece() {
            Partida auto = Mesa.nueva().miTurno().mano(ESCUDERO).lider("LIDER_DRAW_EXTRA").partida();
            Partida usado = Mesa.nueva().miTurno().mano(ESCUDERO).lider("LIDER_DOUBLE_SIEGE").liderUsado().partida();

            assertThat(JugadasValidas.describir(auto)).doesNotContain("usar_lider");
            assertThat(JugadasValidas.describir(usado)).doesNotContain("usar_lider");
            assertThatThrownBy(() -> JugadasValidas.usarLider(auto, null, null)).hasMessageContaining("automático");
            assertThatThrownBy(() -> JugadasValidas.usarLider(usado, null, null)).hasMessageContaining("Ya usaste");
        }
    }
}
