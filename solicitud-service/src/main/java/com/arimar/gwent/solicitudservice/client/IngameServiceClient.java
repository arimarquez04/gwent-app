package com.arimar.gwent.solicitudservice.client;

import com.arimar.gwent.communication.error.RemoteServiceErrorMapper;
import com.arimar.gwent.communication.invoker.GenericRestInvoker;
import com.arimar.gwent.communication.invoker.ServiceCallResponse;
import com.arimar.gwent.solicitudservice.client.config.IngameServiceConfig;
import com.arimar.gwent.solicitudservice.client.dto.CreatePartidaRequest;
import com.arimar.gwent.solicitudservice.client.dto.MazoResponse;
import com.arimar.gwent.solicitudservice.client.dto.PartidaResponse;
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
public class IngameServiceClient {

    private final IngameServiceConfig cfg;
    private final GenericRestInvoker invoker;
    private final RemoteServiceErrorMapper errorMapper;

    public MazoResponse getMazo(Long mazoId) {
        String url = cfg.getBaseUrl() + cfg.getMazosUrl() + "/" + mazoId;
        log.debug("Validando mazo id={} en ingame-service", mazoId);
        ServiceCallResponse<MazoResponse> response = invoker.exchange(
                HttpMethod.GET, url, null, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok().getData();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public Long crearPartida(UUID oponenteId, Long mazoId, Long mazoOponenteId) {
        String url = cfg.getBaseUrl() + cfg.getPartidasUrl();
        CreatePartidaRequest body = new CreatePartidaRequest(oponenteId, mazoId, mazoOponenteId);

        log.info("Creando partida en ingame-service: oponenteId={} mazoId={} mazoOponenteId={}", oponenteId, mazoId, mazoOponenteId);

        ServiceCallResponse<PartidaResponse> response = invoker.exchange(
                HttpMethod.POST, url, body, Map.of(), new ParameterizedTypeReference<>() {});

        if (response.isOk()) {
            Long partidaId = response.ok().getData().getId();
            log.info("Partida creada correctamente: partidaId={}", partidaId);
            return partidaId;
        }
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }
}
