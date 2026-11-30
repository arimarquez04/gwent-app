package com.arimar.gwent.bff.controller;

import com.arimar.gwent.bff.client.SolicitudServiceClient;
import com.arimar.gwent.bff.dto.solicitud.AceptarSolicitudRequest;
import com.arimar.gwent.bff.dto.solicitud.CreateSolicitudRequest;
import com.arimar.gwent.bff.dto.solicitud.SolicitudDTO;
import com.arimar.gwent.common.response.GenericResponseDTO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/solicitudes")
@RequiredArgsConstructor
public class SolicitudGatewayController {

    private final SolicitudServiceClient solicitudClient;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GenericResponseDTO<SolicitudDTO> crear(@Valid @RequestBody CreateSolicitudRequest req) {
        return solicitudClient.crearSolicitud(req);
    }

    @GetMapping("/recibidas")
    public GenericResponseDTO<List<SolicitudDTO>> recibidas() {
        return solicitudClient.getSolicitudesRecibidas();
    }

    @GetMapping("/enviadas")
    public GenericResponseDTO<List<SolicitudDTO>> enviadas() {
        return solicitudClient.getSolicitudesEnviadas();
    }

    @PostMapping("/{id}/aceptar")
    public GenericResponseDTO<SolicitudDTO> aceptar(@PathVariable Long id,
                                                     @Valid @RequestBody AceptarSolicitudRequest req) {
        return solicitudClient.aceptarSolicitud(id, req);
    }

    @PostMapping("/{id}/rechazar")
    public GenericResponseDTO<SolicitudDTO> rechazar(@PathVariable Long id) {
        return solicitudClient.rechazarSolicitud(id);
    }

    @PostMapping("/{id}/cancelar")
    public GenericResponseDTO<SolicitudDTO> cancelar(@PathVariable Long id) {
        return solicitudClient.cancelarSolicitud(id);
    }
}
