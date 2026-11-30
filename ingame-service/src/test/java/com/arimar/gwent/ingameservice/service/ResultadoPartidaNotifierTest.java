package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.client.JugadorServiceClient;
import com.arimar.gwent.ingameservice.domain.enums.EstadoPartida;
import com.arimar.gwent.ingameservice.entity.Partida;
import com.arimar.gwent.ingameservice.repository.PartidaRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.*;

/** DT-11: el resultado se envía después del commit, se marca solo si funcionó y se reintenta. */
@DisplayName("ResultadoPartidaNotifier (DT-11)")
class ResultadoPartidaNotifierTest {

    private final JugadorServiceClient jugadorClient = mock(JugadorServiceClient.class);
    private final PartidaRepository partidaRepo = mock(PartidaRepository.class);
    private final ResultadoPartidaNotifier notificador = new ResultadoPartidaNotifier(jugadorClient, partidaRepo);

    private static Partida terminada(Boolean notificado) {
        Partida p = partidaEnCurso();
        p.setEstado(EstadoPartida.TERMINADA);
        p.setGanadorId(J1);
        p.setResultadoNotificado(notificado);
        return p;
    }

    @AfterEach
    void limpiarSincronizacion() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Nested
    @DisplayName("alTerminar")
    class AlTerminar {

        @Test
        @DisplayName("Con transacción activa no envía hasta el commit")
        void esperaAlCommit() {
            TransactionSynchronizationManager.initSynchronization();
            Partida p = terminada(null);

            notificador.alTerminar(p);

            assertThat(p.getResultadoNotificado()).isFalse();
            verifyNoInteractions(jugadorClient);

            List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
            syncs.forEach(TransactionSynchronization::afterCommit);

            verify(jugadorClient).reportMatchResult(p.getId(), J1, J2, J1, false);
            verify(partidaRepo).marcarResultadoNotificado(p.getId());
            assertThat(p.getResultadoNotificado()).isTrue();
        }

        @Test
        @DisplayName("Si la transacción se revierte, no envía nada")
        void rollbackNoEnvia() {
            TransactionSynchronizationManager.initSynchronization();
            Partida p = terminada(null);

            notificador.alTerminar(p);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

            verifyNoInteractions(jugadorClient);
        }

        @Test
        @DisplayName("Sin transacción activa (tests unitarios) envía en el momento")
        void sinTransaccion() {
            Partida p = terminada(null);

            notificador.alTerminar(p);

            verify(jugadorClient).reportMatchResult(p.getId(), J1, J2, J1, false);
            assertThat(p.getResultadoNotificado()).isTrue();
        }

        @Test
        @DisplayName("Si jugador-service falla, la partida queda pendiente y no se propaga el error")
        void fallaQuedaPendiente() {
            doThrow(new RuntimeException("jugador-service caído"))
                    .when(jugadorClient).reportMatchResult(any(), any(), any(), any(), anyBoolean());
            Partida p = terminada(null);

            assertThatCode(() -> notificador.alTerminar(p)).doesNotThrowAnyException();

            assertThat(p.getResultadoNotificado()).isFalse();
            verify(partidaRepo, never()).marcarResultadoNotificado(any());
        }
    }

    @Nested
    @DisplayName("Reintentos")
    class Reintentos {

        @Test
        @DisplayName("Reintenta una partida terminada con el resultado pendiente")
        void pendiente() {
            Partida p = terminada(false);

            notificador.reintentarSiPendiente(p);

            verify(jugadorClient).reportMatchResult(p.getId(), J1, J2, J1, false);
            assertThat(p.getResultadoNotificado()).isTrue();
        }

        @Test
        @DisplayName("No reintenta si ya se registró, si es anterior al mecanismo (null) o si no terminó")
        void noReintenta() {
            Partida enCurso = terminada(false);
            enCurso.setEstado(EstadoPartida.EN_CURSO);

            notificador.reintentarSiPendiente(terminada(true));
            notificador.reintentarSiPendiente(terminada(null));
            notificador.reintentarSiPendiente(enCurso);

            verifyNoInteractions(jugadorClient);
        }

        @Test
        @DisplayName("reintentarPendientes recorre las pendientes del jugador")
        void pendientesDelJugador() {
            Partida a = terminada(false);
            Partida b = terminada(false);
            when(partidaRepo.findPendientesDeNotificar(EstadoPartida.TERMINADA, J1)).thenReturn(List.of(a, b));

            notificador.reintentarPendientes(J1);

            verify(jugadorClient).reportMatchResult(eq(a.getId()), any(), any(), any(), anyBoolean());
            verify(jugadorClient).reportMatchResult(eq(b.getId()), any(), any(), any(), anyBoolean());
        }

        private static <T> T eq(T valor) {
            return org.mockito.ArgumentMatchers.eq(valor);
        }
    }
}
