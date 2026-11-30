package com.arimar.gwent.ingameservice.repository;

import com.arimar.gwent.ingameservice.domain.enums.EstadoPartida;
import com.arimar.gwent.ingameservice.entity.Partida;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

public interface PartidaRepository extends JpaRepository<Partida, Long> {

    @Query("SELECT p FROM Partida p WHERE p.estado <> :estado AND (p.jugadorUnoId = :jugadorId OR p.jugadorDosId = :jugadorId)")
    List<Partida> findActiveByJugadorId(@Param("estado") EstadoPartida estado, @Param("jugadorId") UUID jugadorId);

    /** true si el mazo se usó en alguna partida (de cualquier estado), como J1 o como J2. */
    boolean existsByMazoJugadorUnoIdOrMazoJugadorDosId(Long mazoJugadorUnoId, Long mazoJugadorDosId);

    /** Partidas terminadas del jugador con el resultado todavía sin registrar en jugador-service (DT-11). */
    @Query("SELECT p FROM Partida p WHERE p.estado = :estado AND p.resultadoNotificado = false"
            + " AND (p.jugadorUnoId = :jugadorId OR p.jugadorDosId = :jugadorId)")
    List<Partida> findPendientesDeNotificar(@Param("estado") EstadoPartida estado, @Param("jugadorId") UUID jugadorId);

    // REQUIRES_NEW: ResultadoPartidaNotifier lo llama desde afterCommit, cuando la transacción de la partida ya terminó;
    // con REQUIRED el UPDATE intentaba sumarse a esa transacción cerrada y fallaba (MarcarResultadoDespuesDelCommitTest).
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query("UPDATE Partida p SET p.resultadoNotificado = true WHERE p.id = :id")
    int marcarResultadoNotificado(@Param("id") Long id);
}
