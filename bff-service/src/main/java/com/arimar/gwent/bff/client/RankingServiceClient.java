package com.arimar.gwent.bff.client;

import com.arimar.gwent.bff.client.config.RankingServiceConfig;
import com.arimar.gwent.bff.dto.ranking.RankingEntryDTO;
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
public class RankingServiceClient {

    private final RankingServiceConfig cfg;
    private final GenericRestInvoker invoker;
    private final RemoteServiceErrorMapper errorMapper;

    public GenericResponseDTO<List<RankingEntryDTO>> getLeaderboard(int top) {
        String url = cfg.getBaseUrl() + cfg.getLeaderboardUrl() + "?top=" + top;
        ServiceCallResponse<List<RankingEntryDTO>> response = invoker.exchange(
                HttpMethod.GET, url, null, Map.of(),
                new ParameterizedTypeReference<>() {}
        );
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public GenericResponseDTO<RankingEntryDTO> getMyRank() {
        String url = cfg.getBaseUrl() + cfg.getMyRankUrl();
        ServiceCallResponse<RankingEntryDTO> response = invoker.exchange(
                HttpMethod.GET, url, null, Map.of(),
                new ParameterizedTypeReference<>() {}
        );
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }
}
