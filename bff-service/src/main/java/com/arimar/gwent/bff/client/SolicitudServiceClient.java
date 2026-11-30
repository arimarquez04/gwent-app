package com.arimar.gwent.bff.client;

import com.arimar.gwent.bff.client.config.SolicitudServiceConfig;
import com.arimar.gwent.bff.dto.solicitud.AceptarSolicitudRequest;
import com.arimar.gwent.bff.dto.solicitud.CreateSolicitudRequest;
import com.arimar.gwent.bff.dto.solicitud.SolicitudDTO;
import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.communication.error.RemoteServiceErrorMapper;
import com.arimar.gwent.communication.invoker.GenericRestInvoker;
import com.arimar.gwent.communication.invoker.ServiceCallResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class SolicitudServiceClient {

    private final SolicitudServiceConfig cfg;
    private final GenericRestInvoker invoker;
    private final RemoteServiceErrorMapper errorMapper;

    public GenericResponseDTO<SolicitudDTO> crearSolicitud(CreateSolicitudRequest body) {
        String url = cfg.getBaseUrl() + cfg.getSolicitudesUrl();
        ServiceCallResponse<SolicitudDTO> response = invoker.exchange(
                HttpMethod.POST, url, body, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public GenericResponseDTO<List<SolicitudDTO>> getSolicitudesRecibidas() {
        String url = cfg.getBaseUrl() + cfg.getRecibidasUrl();
        ServiceCallResponse<List<SolicitudDTO>> response = invoker.exchange(
                HttpMethod.GET, url, null, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public GenericResponseDTO<List<SolicitudDTO>> getSolicitudesEnviadas() {
        String url = cfg.getBaseUrl() + cfg.getEnviadasUrl();
        ServiceCallResponse<List<SolicitudDTO>> response = invoker.exchange(
                HttpMethod.GET, url, null, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public GenericResponseDTO<SolicitudDTO> aceptarSolicitud(Long id, AceptarSolicitudRequest body) {
        String url = cfg.getBaseUrl() + cfg.getSolicitudesUrl() + "/" + id + "/aceptar";
        ServiceCallResponse<SolicitudDTO> response = invoker.exchange(
                HttpMethod.POST, url, body, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public GenericResponseDTO<SolicitudDTO> rechazarSolicitud(Long id) {
        String url = cfg.getBaseUrl() + cfg.getSolicitudesUrl() + "/" + id + "/rechazar";
        ServiceCallResponse<SolicitudDTO> response = invoker.exchange(
                HttpMethod.POST, url, null, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public GenericResponseDTO<SolicitudDTO> cancelarSolicitud(Long id) {
        String url = cfg.getBaseUrl() + cfg.getSolicitudesUrl() + "/" + id + "/cancelar";
        ServiceCallResponse<SolicitudDTO> response = invoker.exchange(
                HttpMethod.POST, url, null, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }
}
