package com.arimar.gwent.bff.controller;

import com.arimar.gwent.bff.client.RankingServiceClient;
import com.arimar.gwent.bff.dto.ranking.RankingEntryDTO;
import com.arimar.gwent.common.response.GenericResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/ranking")
@RequiredArgsConstructor
public class RankingGatewayController {

    private final RankingServiceClient rankingClient;

    @GetMapping("/leaderboard")
    public GenericResponseDTO<List<RankingEntryDTO>> getLeaderboard(
            @RequestParam(defaultValue = "10") int top) {
        return rankingClient.getLeaderboard(top);
    }

    @GetMapping("/me")
    public GenericResponseDTO<RankingEntryDTO> getMyRank() {
        return rankingClient.getMyRank();
    }
}
