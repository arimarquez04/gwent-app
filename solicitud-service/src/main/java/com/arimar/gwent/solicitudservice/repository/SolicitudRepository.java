package com.arimar.gwent.solicitudservice.repository;

import com.arimar.gwent.solicitudservice.domain.EstadoSolicitud;
import com.arimar.gwent.solicitudservice.entity.Solicitud;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SolicitudRepository extends JpaRepository<Solicitud, Long> {

    List<Solicitud> findByJugadorOponenteIdAndEstado(UUID jugadorOponenteId, EstadoSolicitud estado);

    List<Solicitud> findByJugadorCreadorIdAndEstado(UUID jugadorCreadorId, EstadoSolicitud estado);
}
