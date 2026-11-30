package com.arimar.gwent.ingameservice.repository;

import com.arimar.gwent.ingameservice.domain.enums.EstadoMazo;
import com.arimar.gwent.ingameservice.domain.enums.Faccion;
import com.arimar.gwent.ingameservice.entity.Mazo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Todas las consultas por jugador excluyen los mazos archivados (deletedAt != null, DT-16).
 * findById no los filtra: quien lo use debe comprobar {@link Mazo#isArchivado()}.
 */
public interface MazoRepository extends JpaRepository<Mazo, Long> {

    List<Mazo> findByJugadorIdAndDeletedAtIsNull(UUID jugadorId);

    long countByJugadorIdAndFaccionAndDeletedAtIsNull(UUID jugadorId, Faccion faccion);

    Optional<Mazo> findByJugadorIdAndEstadoAndFaccionAndDeletedAtIsNull(UUID jugadorId, EstadoMazo estado, Faccion faccion);
}
