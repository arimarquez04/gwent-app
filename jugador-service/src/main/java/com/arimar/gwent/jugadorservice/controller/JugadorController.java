package com.arimar.gwent.jugadorservice.controller;

import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.jugadorservice.config.security.ActorResolver;
import com.arimar.gwent.jugadorservice.domain.player.JugadorService;
import com.arimar.gwent.jugadorservice.dto.CreatePlayerRequest;
import com.arimar.gwent.jugadorservice.dto.MatchResultRequest;
import com.arimar.gwent.jugadorservice.dto.PlayerProfileDTO;
import com.arimar.gwent.jugadorservice.dto.UpdatePlayerRequest;
import com.arimar.gwent.security.actor.Actor;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class JugadorController {

    private final JugadorService jugadorService;
    private final ActorResolver actorResolver;

    @Value("${spring.application.name}")
    private String serviceName;

    public JugadorController(JugadorService jugadorService, ActorResolver actorResolver) {
        this.jugadorService = jugadorService;
        this.actorResolver = actorResolver;
    }

    @PostMapping("/players")
    @ResponseStatus(HttpStatus.CREATED)
    public GenericResponseDTO<PlayerProfileDTO> createProfile(@Valid @RequestBody CreatePlayerRequest req,
                                                              BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            throw new IllegalArgumentException(bindingResult.getAllErrors().get(0).getDefaultMessage());
        }
        Actor actor = actorResolver.currentActor();
        PlayerProfileDTO profile = jugadorService.createProfile(actor.getUserId(), req.getApodo());
        return GenericResponseDTO.<PlayerProfileDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.CREATED.value())
                .data(profile)
                .build();
    }

    @GetMapping("/players/me")
    public GenericResponseDTO<PlayerProfileDTO> getProfile() {
        Actor actor = actorResolver.currentActor();
        PlayerProfileDTO profile = jugadorService.getProfile(actor.getUserId());
        return GenericResponseDTO.<PlayerProfileDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(profile)
                .build();
    }

    @GetMapping("/players/{playerId}")
    public GenericResponseDTO<PlayerProfileDTO> getPublicProfile(@PathVariable UUID playerId) {
        return GenericResponseDTO.<PlayerProfileDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(jugadorService.getPublicProfile(playerId))
                .build();
    }

    @PatchMapping("/players/me")
    public GenericResponseDTO<PlayerProfileDTO> updateProfile(@Valid @RequestBody UpdatePlayerRequest req) {
        Actor actor = actorResolver.currentActor();
        PlayerProfileDTO profile = jugadorService.updateProfile(actor.getUserId(), req);
        return GenericResponseDTO.<PlayerProfileDTO>builder()
                .serviceOrigin(serviceName)
                .status(HttpStatus.OK.value())
                .data(profile)
                .build();
    }

    @PostMapping("/players/match-result")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reportMatchResult(@RequestBody MatchResultRequest req) {
        jugadorService.reportMatchResult(req);
    }
}
