package com.arimar.gwent.rankingservice.service;

import com.arimar.gwent.rankingservice.dto.RankingEntryDTO;
import com.arimar.gwent.rankingservice.entity.JugadorRankingEntity;
import com.arimar.gwent.rankingservice.repository.RankingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RankingService {

    private final RankingRepository repo;

    public List<RankingEntryDTO> getLeaderboard(int top) {
        int limite = Math.min(Math.max(top, 1), 100);
        List<JugadorRankingEntity> jugadores = repo.findLeaderboard(PageRequest.of(0, limite));
        log.info("Leaderboard solicitado: top={} (clamp→{}) → {} jugadores devueltos",
                top, limite, jugadores.size());
        List<RankingEntryDTO> result = new ArrayList<>();
        for (int i = 0; i < jugadores.size(); i++) {
            result.add(toDTO(jugadores.get(i), i + 1));
        }
        if (log.isDebugEnabled()) {
            result.forEach(e -> log.debug("  #{} {} — V:{} D:{} E:{} tasa:{}",
                    e.getPosicion(), e.getApodo(),
                    e.getVictorias(), e.getDerrotas(), e.getEmpates(), e.getTasaVictorias()));
        }
        return result;
    }

    public RankingEntryDTO getMyRank(UUID jugadorId) {
        List<JugadorRankingEntity> todos = repo.findLeaderboard(Pageable.unpaged());
        for (int i = 0; i < todos.size(); i++) {
            if (todos.get(i).getUserId().equals(jugadorId)) {
                RankingEntryDTO entry = toDTO(todos.get(i), i + 1);
                log.info("Rango de {}: posicion={} de {} jugadores — V:{} D:{} E:{} tasa:{}",
                        todos.get(i).getApodo(), entry.getPosicion(), todos.size(),
                        entry.getVictorias(), entry.getDerrotas(), entry.getEmpates(),
                        entry.getTasaVictorias());
                return entry;
            }
        }
        log.warn("Jugador {} no encontrado en el ranking (sin perfil en gw_jugador)", jugadorId);
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Player not found in ranking");
    }

    private RankingEntryDTO toDTO(JugadorRankingEntity e, int posicion) {
        int total = e.getVictorias() + e.getDerrotas() + e.getEmpates();
        double tasa = total > 0 ? (double) e.getVictorias() / total : 0.0;
        return RankingEntryDTO.builder()
                .posicion(posicion)
                .jugadorId(e.getUserId())
                .apodo(e.getApodo())
                .avatarUrl(e.getAvatarUrl())
                .nivel(e.getNivel())
                .victorias(e.getVictorias())
                .derrotas(e.getDerrotas())
                .empates(e.getEmpates())
                .totalPartidas(total)
                .tasaVictorias(Math.round(tasa * 1000.0) / 1000.0)
                .build();
    }
}
