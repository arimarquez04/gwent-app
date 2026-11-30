package com.arimar.gwent.rankingservice.controller;

import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.rankingservice.config.security.ActorResolver;
import com.arimar.gwent.rankingservice.dto.RankingEntryDTO;
import com.arimar.gwent.rankingservice.service.RankingService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/ranking/v1")
@RequiredArgsConstructor
public class RankingController {

    private final RankingService rankingService;
    private final ActorResolver actorResolver;

    @Value("${spring.application.name}")
    private String serviceName;

    @GetMapping("/leaderboard")
    public GenericResponseDTO<List<RankingEntryDTO>> getLeaderboard(
            @RequestParam(defaultValue = "10") int top) {
        return GenericResponseDTO.<List<RankingEntryDTO>>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(rankingService.getLeaderboard(top))
                .build();
    }

    @GetMapping("/players/me")
    public GenericResponseDTO<RankingEntryDTO> getMyRank() {
        UUID jugadorId = actorResolver.currentActor().getUserId();
        return GenericResponseDTO.<RankingEntryDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(rankingService.getMyRank(jugadorId))
                .build();
    }
}
