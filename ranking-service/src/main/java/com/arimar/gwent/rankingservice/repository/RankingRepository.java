package com.arimar.gwent.rankingservice.repository;

import com.arimar.gwent.rankingservice.entity.JugadorRankingEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface RankingRepository extends JpaRepository<JugadorRankingEntity, UUID> {

    @Query("SELECT j FROM JugadorRankingEntity j ORDER BY j.victorias DESC, j.nivel DESC, j.createdAt ASC")
    List<JugadorRankingEntity> findLeaderboard(Pageable pageable);
}
