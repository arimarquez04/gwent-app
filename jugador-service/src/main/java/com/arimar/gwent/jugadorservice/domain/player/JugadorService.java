package com.arimar.gwent.jugadorservice.domain.player;

import com.arimar.gwent.common.exception.InternalService4xxErrorException;
import com.arimar.gwent.jugadorservice.client.IngameServiceClient;
import com.arimar.gwent.jugadorservice.dto.MatchResultRequest;
import com.arimar.gwent.jugadorservice.dto.PlayerProfileDTO;
import com.arimar.gwent.jugadorservice.dto.ResultadoPartidaResponse;
import com.arimar.gwent.jugadorservice.dto.UpdatePlayerRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
public class JugadorService {

    private final JugadorRepository jugadorRepository;
    private final ResultadoPartidaRepository resultadoRepository;
    private final IngameServiceClient ingameClient;

    public JugadorService(JugadorRepository jugadorRepository, ResultadoPartidaRepository resultadoRepository,
                          IngameServiceClient ingameClient) {
        this.jugadorRepository = jugadorRepository;
        this.resultadoRepository = resultadoRepository;
        this.ingameClient = ingameClient;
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

    /**
     * Suma el resultado de una partida a las estadísticas de sus dos jugadores.
     *
     * <ul>
     *   <li><b>Idempotente</b> por {@code partidaId} (DT-11): un reenvío se ignora.</li>
     *   <li><b>Verificado</b> contra ingame-service, la fuente de verdad (DT-13): la partida tiene que existir, estar
     *       TERMINADA, haberla jugado quien llama (ingame lo exige) y coincidir jugadores, ganador y empate. Las
     *       estadísticas se aplican con los datos de ingame, no con los del body. Así, aunque cualquier JWT válido
     *       pueda llamar a este endpoint, solo se pueden registrar resultados verdaderos.</li>
     * </ul>
     */
    @Transactional
    public void reportMatchResult(MatchResultRequest req) {
        if (req.getPartidaId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "partidaId is required");
        }
        // Dos envíos simultáneos chocan en la PK de gw_resultado_partida: uno responde 409 y su reintento se ignora acá.
        if (resultadoRepository.existsById(req.getPartidaId())) {
            log.info("Resultado de la partida {} ya registrado: se ignora el reenvío", req.getPartidaId());
            return;
        }

        ResultadoPartidaResponse real = verificarConIngame(req);

        JugadorEntity j1 = jugadorRepository.findById(real.getJugadorUnoId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Player not found: " + real.getJugadorUnoId()));
        JugadorEntity j2 = jugadorRepository.findById(real.getJugadorDosId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Player not found: " + real.getJugadorDosId()));

        if (real.isEmpate()) {
            j1.setEmpates(j1.getEmpates() + 1);
            j2.setEmpates(j2.getEmpates() + 1);
        } else if (real.getGanadorId() != null) {
            if (real.getGanadorId().equals(real.getJugadorUnoId())) {
                j1.setVictorias(j1.getVictorias() + 1);
                j2.setDerrotas(j2.getDerrotas() + 1);
            } else {
                j2.setVictorias(j2.getVictorias() + 1);
                j1.setDerrotas(j1.getDerrotas() + 1);
            }
        }

        jugadorRepository.save(j1);
        jugadorRepository.save(j2);
        resultadoRepository.save(new ResultadoPartidaEntity(req.getPartidaId()));
        log.info("Resultado registrado: partida={} ganador={} empate={}",
                req.getPartidaId(), real.getGanadorId(), real.isEmpate());
    }

    private ResultadoPartidaResponse verificarConIngame(MatchResultRequest req) {
        Long id = req.getPartidaId();
        ResultadoPartidaResponse real;
        try {
            real = ingameClient.getResultado(id);
        } catch (InternalService4xxErrorException e) {
            // 404 de ingame: la partida no existe o quien llama no la jugó
            log.warn("Resultado rechazado: partida {} inexistente o ajena a quien llama ({})", id, e.getHttpStatus());
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Match " + id + " not found in ingame-service or not played by the caller");
        } catch (RuntimeException e) {
            // 5xx o transporte: no se puede verificar ahora; ingame-service lo deja pendiente y reintenta
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Cannot verify match " + id + " with ingame-service; retry later");
        }

        if (!"TERMINADA".equals(real.getEstado())) {
            log.warn("Resultado rechazado: la partida {} no terminó (estado {})", id, real.getEstado());
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Match " + id + " is not finished");
        }
        // Sin Set.of: el body puede traer ids nulos o repetidos, y eso debe ser 422, no una excepción
        boolean mismosJugadores = new HashSet<>(Arrays.asList(real.getJugadorUnoId(), real.getJugadorDosId()))
                .equals(new HashSet<>(Arrays.asList(req.getJugadorUnoId(), req.getJugadorDosId())));
        if (!mismosJugadores || !Objects.equals(real.getGanadorId(), req.getGanadorId())
                || real.isEmpate() != req.isEmpate()) {
            log.warn("Resultado rechazado: no coincide con ingame-service para la partida {}", id);
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Reported result for match " + id + " does not match ingame-service");
        }
        return real;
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
