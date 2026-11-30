package com.arimar.gwent.bff.controller;

import com.arimar.gwent.bff.client.IngameServiceClient;
import com.arimar.gwent.bff.dto.ingame.JugarCartaRequest;
import com.arimar.gwent.bff.dto.ingame.MulliganRequest;
import com.arimar.gwent.bff.dto.ingame.PartidaDTO;
import com.arimar.gwent.bff.dto.ingame.UsarLiderRequest;
import com.arimar.gwent.common.response.GenericResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/partidas")
@RequiredArgsConstructor
public class PartidaGatewayController {

    private final IngameServiceClient ingameClient;

    /** Partida en curso del jugador autenticado; 404 si no tiene. */
    @GetMapping("/activa")
    public GenericResponseDTO<PartidaDTO> getPartidaActiva() {
        return ingameClient.getPartidaActiva();
    }

    @GetMapping("/{id}")
    public GenericResponseDTO<PartidaDTO> getPartida(@PathVariable Long id) {
        return ingameClient.getPartida(id);
    }

    @PostMapping("/{id}/mulligan")
    public GenericResponseDTO<PartidaDTO> mulligan(@PathVariable Long id,
                                                    @RequestBody MulliganRequest request) {
        return ingameClient.mulligan(id, request);
    }

    @PostMapping("/{id}/jugar-carta")
    public GenericResponseDTO<PartidaDTO> jugarCarta(@PathVariable Long id,
                                                      @RequestBody JugarCartaRequest request) {
        return ingameClient.jugarCarta(id, request);
    }

    @PostMapping("/{id}/pasar")
    public GenericResponseDTO<PartidaDTO> pasar(@PathVariable Long id) {
        return ingameClient.pasar(id);
    }

    /** Abandonar la partida: el actor pierde y gana el rival. */
    @PostMapping("/{id}/abandonar")
    public GenericResponseDTO<PartidaDTO> abandonar(@PathVariable Long id) {
        return ingameClient.abandonar(id);
    }

    @PostMapping("/{id}/usar-lider")
    public GenericResponseDTO<PartidaDTO> usarLider(@PathVariable Long id,
                                                     @RequestBody(required = false) UsarLiderRequest request) {
        return ingameClient.usarLider(id, request);
    }
}
