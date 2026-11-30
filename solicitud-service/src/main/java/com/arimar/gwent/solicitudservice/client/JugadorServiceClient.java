package com.arimar.gwent.solicitudservice.client;

import com.arimar.gwent.communication.error.RemoteServiceErrorMapper;
import com.arimar.gwent.communication.invoker.GenericRestInvoker;
import com.arimar.gwent.communication.invoker.ServiceCallResponse;
import com.arimar.gwent.solicitudservice.client.config.JugadorServiceConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class JugadorServiceClient {

    private final JugadorServiceConfig cfg;
    private final GenericRestInvoker invoker;
    private final RemoteServiceErrorMapper errorMapper;

    public void validarJugadorExiste(UUID jugadorId) {
        String url = cfg.getBaseUrl() + cfg.getPlayersUrl() + "/" + jugadorId;
        log.debug("Validando existencia del jugador id={} en jugador-service", jugadorId);
        ServiceCallResponse<Object> response = invoker.exchange(
                HttpMethod.GET, url, null, Map.of(), new ParameterizedTypeReference<>() {});
        if (!response.isOk()) {
            throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
        }
        log.debug("Jugador id={} validado correctamente", jugadorId);
    }
}
