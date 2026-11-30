package com.arimar.gwent.jugadorservice.domain.player;

import com.arimar.gwent.jugadorservice.dto.MatchResultRequest;
import com.arimar.gwent.jugadorservice.dto.PlayerProfileDTO;
import com.arimar.gwent.jugadorservice.dto.UpdatePlayerRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Slf4j
@Service
public class JugadorService {

    private final JugadorRepository jugadorRepository;
    private final ResultadoPartidaRepository resultadoRepository;

    public JugadorService(JugadorRepository jugadorRepository, ResultadoPartidaRepository resultadoRepository) {
        this.jugadorRepository = jugadorRepository;
        this.resultadoRepository = resultadoRepository;
    }

    public PlayerProfileDTO createProfile(UUID userId, String apodo) {
        JugadorEntity entity = new JugadorEntity();
        entity.setUserId(userId);
        entity.setApodo(apodo);
        JugadorEntity saved = jugadorRepository.save(entity);
        return toDTO(saved);
    }

    public PlayerProfileDTO getProfile(UUID userId) {
        JugadorEntity entity = jugadorRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Player profile not found"));
        return toDTO(entity);
    }

    public PlayerProfileDTO getPublicProfile(UUID playerId) {
        JugadorEntity entity = jugadorRepository.findById(playerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Player profile not found"));
        return toDTO(entity);
    }

    public PlayerProfileDTO updateProfile(UUID userId, UpdatePlayerRequest req) {
        JugadorEntity entity = jugadorRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Player profile not found"));
        if (req.getApodo() != null) {
            entity.setApodo(req.getApodo());
        }
        if (req.getAvatarUrl() != null) {
            entity.setAvatarUrl(req.getAvatarUrl());
        }
        try {
            return toDTO(jugadorRepository.save(entity));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Apodo already taken");
        }
    }

    @Transactional
    public void reportMatchResult(MatchResultRequest req) {
        // Idempotente por partida: un reenvío de ingame-service no suma dos veces (DT-11).
        // Dos envíos simultáneos chocan en la PK de gw_resultado_partida: uno responde 409 y su reintento se ignora acá.
        if (req.getPartidaId() != null && resultadoRepository.existsById(req.getPartidaId())) {
            log.info("Resultado de la partida {} ya registrado: se ignora el reenvío", req.getPartidaId());
            return;
        }

        JugadorEntity j1 = jugadorRepository.findById(req.getJugadorUnoId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Player not found: " + req.getJugadorUnoId()));
        JugadorEntity j2 = jugadorRepository.findById(req.getJugadorDosId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Player not found: " + req.getJugadorDosId()));

        if (req.isEmpate()) {
            j1.setEmpates(j1.getEmpates() + 1);
            j2.setEmpates(j2.getEmpates() + 1);
        } else if (req.getGanadorId() != null) {
            if (req.getGanadorId().equals(req.getJugadorUnoId())) {
                j1.setVictorias(j1.getVictorias() + 1);
                j2.setDerrotas(j2.getDerrotas() + 1);
            } else {
                j2.setVictorias(j2.getVictorias() + 1);
                j1.setDerrotas(j1.getDerrotas() + 1);
            }
        }

        jugadorRepository.save(j1);
        jugadorRepository.save(j2);
        if (req.getPartidaId() != null) {
            resultadoRepository.save(new ResultadoPartidaEntity(req.getPartidaId()));
        }
        log.info("Resultado registrado: partida={} ganador={} empate={}",
                req.getPartidaId(), req.getGanadorId(), req.isEmpate());
    }

    private PlayerProfileDTO toDTO(JugadorEntity e) {
        return PlayerProfileDTO.builder()
                .userId(e.getUserId())
                .apodo(e.getApodo())
                .avatarUrl(e.getAvatarUrl())
                .nivel(e.getNivel())
                .victorias(e.getVictorias())
                .derrotas(e.getDerrotas())
                .empates(e.getEmpates())
                .createdAt(e.getCreatedAt())
                .build();
    }
}
