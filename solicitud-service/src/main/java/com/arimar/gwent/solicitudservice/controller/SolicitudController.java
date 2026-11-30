package com.arimar.gwent.solicitudservice.controller;

import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.solicitudservice.config.security.ActorResolver;
import com.arimar.gwent.solicitudservice.dto.AceptarSolicitudRequest;
import com.arimar.gwent.solicitudservice.dto.CreateSolicitudRequest;
import com.arimar.gwent.solicitudservice.dto.SolicitudDTO;
import com.arimar.gwent.solicitudservice.service.SolicitudService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/solicitud/v1/solicitudes")
@RequiredArgsConstructor
public class SolicitudController {

    private final SolicitudService solicitudService;
    private final ActorResolver actorResolver;

    @Value("${spring.application.name}")
    private String serviceName;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GenericResponseDTO<SolicitudDTO> crear(@Valid @RequestBody CreateSolicitudRequest req) {
        UUID creadorId = actorResolver.currentActor().getUserId();
        return GenericResponseDTO.<SolicitudDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.CREATED.value())
                .data(solicitudService.crearSolicitud(creadorId, req))
                .build();
    }

    @GetMapping("/recibidas")
    public GenericResponseDTO<List<SolicitudDTO>> recibidas() {
        UUID oponenteId = actorResolver.currentActor().getUserId();
        return GenericResponseDTO.<List<SolicitudDTO>>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(solicitudService.getSolicitudesRecibidas(oponenteId))
                .build();
    }

    @GetMapping("/enviadas")
    public GenericResponseDTO<List<SolicitudDTO>> enviadas() {
        UUID creadorId = actorResolver.currentActor().getUserId();
        return GenericResponseDTO.<List<SolicitudDTO>>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(solicitudService.getSolicitudesEnviadas(creadorId))
                .build();
    }

    @PostMapping("/{id}/aceptar")
    public GenericResponseDTO<SolicitudDTO> aceptar(@PathVariable Long id,
                                                     @Valid @RequestBody AceptarSolicitudRequest req) {
        UUID oponenteId = actorResolver.currentActor().getUserId();
        return GenericResponseDTO.<SolicitudDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(solicitudService.aceptarSolicitud(id, oponenteId, req))
                .build();
    }

    @PostMapping("/{id}/rechazar")
    public GenericResponseDTO<SolicitudDTO> rechazar(@PathVariable Long id) {
        UUID oponenteId = actorResolver.currentActor().getUserId();
        return GenericResponseDTO.<SolicitudDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(solicitudService.rechazarSolicitud(id, oponenteId))
                .build();
    }

    @PostMapping("/{id}/cancelar")
    public GenericResponseDTO<SolicitudDTO> cancelar(@PathVariable Long id) {
        UUID creadorId = actorResolver.currentActor().getUserId();
        return GenericResponseDTO.<SolicitudDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(solicitudService.cancelarSolicitud(id, creadorId))
                .build();
    }
}
