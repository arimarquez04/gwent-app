package com.arimar.gwent.jugadorservice.domain.player;

import com.arimar.gwent.common.exception.InternalService4xxErrorException;
import com.arimar.gwent.common.exception.InternalService5xxErrorException;
import com.arimar.gwent.jugadorservice.client.IngameServiceClient;
import com.arimar.gwent.jugadorservice.dto.MatchResultRequest;
import com.arimar.gwent.jugadorservice.dto.ResultadoPartidaResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** POST /players/match-result: idempotente (DT-11) y verificado contra ingame-service (DT-13). */
@DisplayName("JugadorService.reportMatchResult")
class JugadorServiceMatchResultTest {

    private static final UUID J1 = UUID.randomUUID();
    private static final UUID J2 = UUID.randomUUID();
    private static final UUID OTRO = UUID.randomUUID();

    private final JugadorRepository jugadorRepo = mock(JugadorRepository.class);
    private final ResultadoPartidaRepository resultadoRepo = mock(ResultadoPartidaRepository.class);
    private final IngameServiceClient ingame = mock(IngameServiceClient.class);
    private final JugadorService service = new JugadorService(jugadorRepo, resultadoRepo, ingame);

    private final JugadorEntity uno = jugador(J1);
    private final JugadorEntity dos = jugador(J2);

    {
        when(jugadorRepo.findById(J1)).thenReturn(Optional.of(uno));
        when(jugadorRepo.findById(J2)).thenReturn(Optional.of(dos));
    }

    private static JugadorEntity jugador(UUID id) {
        JugadorEntity e = new JugadorEntity();
        e.setUserId(id);
        e.setVictorias(0);
        e.setDerrotas(0);
        e.setEmpates(0);
        return e;
    }

    private static MatchResultRequest reporte(Long partidaId, UUID j1, UUID j2, UUID ganador, boolean empate) {
        MatchResultRequest r = new MatchResultRequest();
        r.setPartidaId(partidaId);
        r.setJugadorUnoId(j1);
        r.setJugadorDosId(j2);
        r.setGanadorId(ganador);
        r.setEmpate(empate);
        return r;
    }

    /** Lo que dice ingame-service de la partida. */
    private void ingameDice(Long partidaId, String estado, UUID ganador, boolean empate) {
        ResultadoPartidaResponse r = new ResultadoPartidaResponse();
        r.setPartidaId(partidaId);
        r.setEstado(estado);
        r.setJugadorUnoId(J1);
        r.setJugadorDosId(J2);
        r.setGanadorId(ganador);
        r.setEmpate(empate);
        when(ingame.getResultado(partidaId)).thenReturn(r);
    }

    private static void assertRechazo(Runnable llamada, HttpStatus status, String fragmento) {
        assertThatThrownBy(llamada::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(status);
                    assertThat(((ResponseStatusException) e).getReason()).contains(fragmento);
                });
    }

    private void nadaCambio() {
        assertThat(uno.getVictorias() + uno.getDerrotas() + uno.getEmpates()).isZero();
        assertThat(dos.getVictorias() + dos.getDerrotas() + dos.getEmpates()).isZero();
        verify(resultadoRepo, never()).save(any());
    }

    @Nested
    @DisplayName("Resultados verdaderos")
    class Verdaderos {

        @Test
        @DisplayName("Verificado con ingame: suma victoria y derrota y registra la partida")
        void registra() {
            ingameDice(7L, "TERMINADA", J1, false);

            service.reportMatchResult(reporte(7L, J1, J2, J1, false));

            assertThat(uno.getVictorias()).isEqualTo(1);
            assertThat(dos.getDerrotas()).isEqualTo(1);
            verify(resultadoRepo).save(argThat(r -> r.getPartidaId().equals(7L)));
        }

        @Test
        @DisplayName("Los jugadores pueden venir en otro orden (la vista del que reporta)")
        void ordenInvertido() {
            ingameDice(7L, "TERMINADA", J2, false);

            service.reportMatchResult(reporte(7L, J2, J1, J2, false));

            assertThat(dos.getVictorias()).isEqualTo(1);
            assertThat(uno.getDerrotas()).isEqualTo(1);
        }

        @Test
        @DisplayName("Empate verificado: un empate para cada uno")
        void empate() {
            ingameDice(8L, "TERMINADA", null, true);

            service.reportMatchResult(reporte(8L, J1, J2, null, true));

            assertThat(uno.getEmpates()).isEqualTo(1);
            assertThat(dos.getEmpates()).isEqualTo(1);
        }

        @Test
        @DisplayName("Reenvío de una partida ya registrada: no suma ni consulta a ingame")
        void reenvio() {
            when(resultadoRepo.existsById(7L)).thenReturn(true);

            service.reportMatchResult(reporte(7L, J1, J2, J1, false));

            nadaCambio();
            verifyNoInteractions(ingame);
        }
    }

    @Nested
    @DisplayName("Resultados falsos o no verificables (DT-13)")
    class Falsos {

        @Test
        @DisplayName("Sin partidaId → 400 (antes sumaba sin deduplicar)")
        void sinPartidaId() {
            assertRechazo(() -> service.reportMatchResult(reporte(null, J1, J2, J1, false)),
                    HttpStatus.BAD_REQUEST, "partidaId is required");
            nadaCambio();
        }

        @Test
        @DisplayName("Partida inexistente o que quien llama no jugó (404 de ingame) → 422")
        void inexistenteOAjena() {
            when(ingame.getResultado(99L)).thenThrow(
                    new InternalService4xxErrorException("ingame-service", HttpStatus.NOT_FOUND, null));

            assertRechazo(() -> service.reportMatchResult(reporte(99L, J1, J2, J1, false)),
                    HttpStatus.UNPROCESSABLE_ENTITY, "not found in ingame-service");
            nadaCambio();
        }

        @Test
        @DisplayName("Partida que todavía no terminó → 422 y NO queda registrada (no bloquea el resultado real)")
        void noTerminada() {
            ingameDice(10L, "EN_CURSO", null, false);

            assertRechazo(() -> service.reportMatchResult(reporte(10L, J1, J2, J1, false)),
                    HttpStatus.UNPROCESSABLE_ENTITY, "is not finished");
            nadaCambio();
        }

        @Test
        @DisplayName("Ganador distinto al real → 422")
        void ganadorFalso() {
            ingameDice(7L, "TERMINADA", J2, false);

            assertRechazo(() -> service.reportMatchResult(reporte(7L, J1, J2, J1, false)),
                    HttpStatus.UNPROCESSABLE_ENTITY, "does not match");
            nadaCambio();
        }

        @Test
        @DisplayName("Jugadores distintos a los reales (cargarle una derrota a un tercero) → 422")
        void jugadoresFalsos() {
            ingameDice(7L, "TERMINADA", J1, false);

            assertRechazo(() -> service.reportMatchResult(reporte(7L, J1, OTRO, J1, false)),
                    HttpStatus.UNPROCESSABLE_ENTITY, "does not match");
            nadaCambio();
        }

        @Test
        @DisplayName("Empate falso → 422")
        void empateFalso() {
            ingameDice(7L, "TERMINADA", J1, false);

            assertRechazo(() -> service.reportMatchResult(reporte(7L, J1, J2, null, true)),
                    HttpStatus.UNPROCESSABLE_ENTITY, "does not match");
            nadaCambio();
        }

        @Test
        @DisplayName("Ids nulos o repetidos en el body → 422, no 500")
        void idsRaros() {
            ingameDice(7L, "TERMINADA", J1, false);

            assertRechazo(() -> service.reportMatchResult(reporte(7L, J1, J1, J1, false)),
                    HttpStatus.UNPROCESSABLE_ENTITY, "does not match");
            assertRechazo(() -> service.reportMatchResult(reporte(7L, null, null, J1, false)),
                    HttpStatus.UNPROCESSABLE_ENTITY, "does not match");
        }

        @Test
        @DisplayName("ingame-service caído → 503 (ingame deja el resultado pendiente y reintenta)")
        void ingameCaido() {
            when(ingame.getResultado(7L)).thenThrow(
                    new InternalService5xxErrorException("ingame-service", HttpStatus.SERVICE_UNAVAILABLE, null));

            assertRechazo(() -> service.reportMatchResult(reporte(7L, J1, J2, J1, false)),
                    HttpStatus.SERVICE_UNAVAILABLE, "retry later");
            nadaCambio();
        }
    }
}
