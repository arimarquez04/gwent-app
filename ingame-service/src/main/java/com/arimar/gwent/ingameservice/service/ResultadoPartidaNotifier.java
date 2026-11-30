package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.client.JugadorServiceClient;
import com.arimar.gwent.ingameservice.domain.enums.EstadoPartida;
import com.arimar.gwent.ingameservice.entity.Partida;
import com.arimar.gwent.ingameservice.repository.PartidaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

/**
 * Envía el resultado de una partida terminada a jugador-service (DT-11).
 *
 * <ul>
 *   <li><b>Después del commit:</b> si la transacción que terminó la partida se revierte, no se envía nada.</li>
 *   <li><b>Idempotente:</b> el body lleva {@code partidaId} y jugador-service ignora los reenvíos.</li>
 *   <li><b>Con reintento:</b> la partida queda con {@code resultadoNotificado = false} hasta que el envío funciona.
 *       Se reintenta cuando un participante consulta esa partida o crea una nueva. No hay job programado porque
 *       jugador-service exige el JWT del usuario y un job no lo tiene (requiere autenticación entre servicios, DT-13).</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ResultadoPartidaNotifier {

    private final JugadorServiceClient jugadorClient;
    private final PartidaRepository partidaRepo;

    /**
     * Llamar dentro de la transacción que deja la partida TERMINADA, <b>antes</b> de guardarla: marca el resultado
     * como pendiente y programa el envío para después del commit. Sin transacción activa (tests unitarios) envía ya.
     */
    public void alTerminar(Partida partida) {
        partida.setResultadoNotificado(false);
        Resultado resultado = Resultado.de(partida);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    if (enviar(resultado)) partida.setResultadoNotificado(true);
                }
            });
        } else if (enviar(resultado)) {
            partida.setResultadoNotificado(true);
        }
    }

    /** Reintenta el envío de esta partida si está terminada y su resultado sigue pendiente. */
    public void reintentarSiPendiente(Partida partida) {
        if (partida.getEstado() == EstadoPartida.TERMINADA && Boolean.FALSE.equals(partida.getResultadoNotificado())
                && enviar(Resultado.de(partida))) {
            partida.setResultadoNotificado(true);
        }
    }

    /** Reintenta todas las partidas terminadas del jugador con el resultado pendiente. */
    public void reintentarPendientes(UUID jugadorId) {
        partidaRepo.findPendientesDeNotificar(EstadoPartida.TERMINADA, jugadorId)
                .forEach(this::reintentarSiPendiente);
    }

    /** @return true si jugador-service registró (o ya tenía) el resultado */
    boolean enviar(Resultado r) {
        try {
            jugadorClient.reportMatchResult(r.partidaId(), r.jugadorUnoId(), r.jugadorDosId(), r.ganadorId(), r.empate());
            partidaRepo.marcarResultadoNotificado(r.partidaId());
            log.info("[P-{}] Resultado registrado en jugador-service", r.partidaId());
            return true;
        } catch (Exception e) {
            // Señal de estadísticas pendientes: la partida queda con resultadoNotificado = false y se reintentará
            log.warn("Failed to update player stats for match {} (se reintentará): {}", r.partidaId(), e.getMessage());
            return false;
        }
    }

    /** Copia de los datos del resultado: la entidad no se lee después del commit. */
    record Resultado(Long partidaId, UUID jugadorUnoId, UUID jugadorDosId, UUID ganadorId, boolean empate) {
        static Resultado de(Partida p) {
            return new Resultado(p.getId(), p.getJugadorUnoId(), p.getJugadorDosId(), p.getGanadorId(), p.isEmpate());
        }
    }
}
