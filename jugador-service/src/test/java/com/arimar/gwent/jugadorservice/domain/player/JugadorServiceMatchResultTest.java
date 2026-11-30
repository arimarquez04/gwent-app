package com.arimar.gwent.jugadorservice.domain.player;

import com.arimar.gwent.jugadorservice.dto.MatchResultRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** POST /players/match-result es idempotente por partida (DT-11). */
@DisplayName("JugadorService.reportMatchResult")
class JugadorServiceMatchResultTest {

    private static final UUID J1 = UUID.randomUUID();
    private static final UUID J2 = UUID.randomUUID();

    private final JugadorRepository jugadorRepo = mock(JugadorRepository.class);
    private final ResultadoPartidaRepository resultadoRepo = mock(ResultadoPartidaRepository.class);
    private final JugadorService service = new JugadorService(jugadorRepo, resultadoRepo);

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

    private static MatchResultRequest resultado(Long partidaId, UUID ganador, boolean empate) {
        MatchResultRequest r = new MatchResultRequest();
        r.setPartidaId(partidaId);
        r.setJugadorUnoId(J1);
        r.setJugadorDosId(J2);
        r.setGanadorId(ganador);
        r.setEmpate(empate);
        return r;
    }

    @Test
    @DisplayName("Primera vez: suma victoria y derrota y registra la partida")
    void primeraVez() {
        service.reportMatchResult(resultado(7L, J1, false));

        assertThat(uno.getVictorias()).isEqualTo(1);
        assertThat(dos.getDerrotas()).isEqualTo(1);
        verify(resultadoRepo).save(argThat(r -> r.getPartidaId().equals(7L) && r.getRegistradoAt() != null));
    }

    @Test
    @DisplayName("Reenvío de una partida ya registrada: no suma nada")
    void reenvio() {
        when(resultadoRepo.existsById(7L)).thenReturn(true);

        service.reportMatchResult(resultado(7L, J1, false));

        assertThat(uno.getVictorias()).isZero();
        assertThat(dos.getDerrotas()).isZero();
        verify(jugadorRepo, never()).save(any());
        verify(resultadoRepo, never()).save(any());
    }

    @Test
    @DisplayName("Empate: suma un empate a cada uno")
    void empate() {
        service.reportMatchResult(resultado(8L, null, true));

        assertThat(uno.getEmpates()).isEqualTo(1);
        assertThat(dos.getEmpates()).isEqualTo(1);
    }

    @Test
    @DisplayName("Sin partidaId (cliente anterior): suma sin deduplicar")
    void sinPartidaId() {
        service.reportMatchResult(resultado(null, J2, false));

        assertThat(dos.getVictorias()).isEqualTo(1);
        verify(resultadoRepo, never()).existsById(any());
        verify(resultadoRepo, never()).save(any());
    }
}
