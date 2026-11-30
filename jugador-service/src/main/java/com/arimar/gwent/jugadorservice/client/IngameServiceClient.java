package com.arimar.gwent.jugadorservice.client;

import com.arimar.gwent.communication.error.RemoteServiceErrorMapper;
import com.arimar.gwent.communication.invoker.GenericRestInvoker;
import com.arimar.gwent.communication.invoker.ServiceCallResponse;
import com.arimar.gwent.jugadorservice.client.config.IngameServiceConfig;
import com.arimar.gwent.jugadorservice.dto.ResultadoPartidaResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Cliente de ingame-service. Usa el JWT de la request entrante (AuthForwardingInterceptor): ingame-service solo
 * devuelve el resultado si ese usuario jugó la partida.
 */
@Component
@RequiredArgsConstructor
public class IngameServiceClient {

    private final IngameServiceConfig cfg;
    private final GenericRestInvoker invoker;
    private final RemoteServiceErrorMapper errorMapper;

    public ResultadoPartidaResponse getResultado(Long partidaId) {
        String url = cfg.getBaseUrl() + cfg.getResultadoUrl().replace("{id}", String.valueOf(partidaId));
        ServiceCallResponse<ResultadoPartidaResponse> response =
                invoker.exchange(HttpMethod.GET, url, null, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk() && response.ok() != null) return response.ok().getData();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }
}
