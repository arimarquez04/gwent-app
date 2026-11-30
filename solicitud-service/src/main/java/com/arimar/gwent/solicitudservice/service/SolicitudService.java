package com.arimar.gwent.solicitudservice.service;

import com.arimar.gwent.solicitudservice.client.IngameServiceClient;
import com.arimar.gwent.solicitudservice.client.JugadorServiceClient;
import com.arimar.gwent.solicitudservice.client.dto.MazoResponse;
import com.arimar.gwent.solicitudservice.domain.EstadoSolicitud;
import com.arimar.gwent.solicitudservice.dto.AceptarSolicitudRequest;
import com.arimar.gwent.solicitudservice.dto.CreateSolicitudRequest;
import com.arimar.gwent.solicitudservice.dto.SolicitudDTO;
import com.arimar.gwent.solicitudservice.entity.Solicitud;
import com.arimar.gwent.solicitudservice.repository.SolicitudRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SolicitudService {

    private final SolicitudRepository repo;
    private final IngameServiceClient ingameClient;
    private final JugadorServiceClient jugadorClient;

    public SolicitudDTO crearSolicitud(UUID creadorId, CreateSolicitudRequest req) {
        if (creadorId.equals(req.getOponenteId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No puedes desafiarte a ti mismo");
        }

        jugadorClient.validarJugadorExiste(req.getOponenteId());

        MazoResponse mazo = ingameClient.getMazo(req.getMazoId());
        if (!"ACTIVO".equals(mazo.getEstado())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "El mazo seleccionado no está activo (estado: " + mazo.getEstado() + ")");
        }
        log.debug("Mazo id={} validado correctamente (estado=ACTIVO)", req.getMazoId());

        Solicitud s = new Solicitud();
        s.setJugadorCreadorId(creadorId);
        s.setJugadorOponenteId(req.getOponenteId());
        s.setMazoCreadorId(req.getMazoId());
        s.setEstado(EstadoSolicitud.PENDIENTE);

        Solicitud saved = repo.save(s);
        log.info("Solicitud creada: id={} creador={} oponente={} mazo={}", saved.getId(), creadorId, req.getOponenteId(), req.getMazoId());
        return toDTO(saved);
    }

    public List<SolicitudDTO> getSolicitudesRecibidas(UUID oponenteId) {
        List<SolicitudDTO> result = repo.findByJugadorOponenteIdAndEstado(oponenteId, EstadoSolicitud.PENDIENTE)
                .stream().map(this::toDTO).toList();
        log.info("Solicitudes recibidas para jugador={}: {} pendientes", oponenteId, result.size());
        return result;
    }

    public List<SolicitudDTO> getSolicitudesEnviadas(UUID creadorId) {
        List<SolicitudDTO> result = repo.findByJugadorCreadorIdAndEstado(creadorId, EstadoSolicitud.PENDIENTE)
                .stream().map(this::toDTO).toList();
        log.info("Solicitudes enviadas por jugador={}: {} pendientes", creadorId, result.size());
        return result;
    }

    public SolicitudDTO aceptarSolicitud(Long id, UUID oponenteId, AceptarSolicitudRequest req) {
        Solicitud s = findOrThrow(id);
        validateOponente(s, oponenteId);
        validatePendiente(s);

        log.info("Aceptando solicitud id={} oponente={} mazoOponente={}", id, oponenteId, req.getMazoId());

        MazoResponse mazo = ingameClient.getMazo(req.getMazoId());
        if (!"ACTIVO".equals(mazo.getEstado())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "El mazo seleccionado no está activo (estado: " + mazo.getEstado() + ")");
        }
        log.debug("Mazo id={} validado correctamente para oponente (estado=ACTIVO)", req.getMazoId());

        // El oponente (B) que acepta se convierte en jugador 1 en ingame-service (actor del JWT).
        // El creador (A) es el oponente en la partida, con su mazo original.
        Long partidaId = ingameClient.crearPartida(
                s.getJugadorCreadorId(),  // oponenteId para ingame-service
                req.getMazoId(),           // mazo del aceptante (jugador 1)
                s.getMazoCreadorId()       // mazo del creador (jugador 2)
        );

        s.setMazoOponenteId(req.getMazoId());
        s.setPartidaId(partidaId);
        s.setEstado(EstadoSolicitud.ACEPTADA);

        Solicitud saved = repo.save(s);
        log.info("Solicitud id={} aceptada → partidaId={}", id, partidaId);
        return toDTO(saved);
    }

    public SolicitudDTO rechazarSolicitud(Long id, UUID oponenteId) {
        Solicitud s = findOrThrow(id);
        validateOponente(s, oponenteId);
        validatePendiente(s);

        s.setEstado(EstadoSolicitud.RECHAZADA);
        Solicitud saved = repo.save(s);
        log.info("Solicitud id={} rechazada por oponente={}", id, oponenteId);
        return toDTO(saved);
    }

    public SolicitudDTO cancelarSolicitud(Long id, UUID creadorId) {
        Solicitud s = findOrThrow(id);
        if (!s.getJugadorCreadorId().equals(creadorId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el creador puede cancelar la solicitud");
        }
        validatePendiente(s);

        s.setEstado(EstadoSolicitud.CANCELADA);
        Solicitud saved = repo.save(s);
        log.info("Solicitud id={} cancelada por creador={}", id, creadorId);
        return toDTO(saved);
    }

    private Solicitud findOrThrow(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no encontrada"));
    }

    private void validateOponente(Solicitud s, UUID oponenteId) {
        if (!s.getJugadorOponenteId().equals(oponenteId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para operar sobre esta solicitud");
        }
    }

    private void validatePendiente(Solicitud s) {
        if (s.getEstado() != EstadoSolicitud.PENDIENTE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La solicitud no está en estado PENDIENTE (estado actual: " + s.getEstado() + ")");
        }
    }

    private SolicitudDTO toDTO(Solicitud s) {
        return SolicitudDTO.builder()
                .id(s.getId())
                .jugadorCreadorId(s.getJugadorCreadorId())
                .jugadorOponenteId(s.getJugadorOponenteId())
                .mazoCreadorId(s.getMazoCreadorId())
                .mazoOponenteId(s.getMazoOponenteId())
                .estado(s.getEstado().name())
                .partidaId(s.getPartidaId())
                .createdAt(s.getCreatedAt())
                .modifiedAt(s.getModifiedAt())
                .build();
    }
}
