package com.arimar.gwent.rankingservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Immutable
@Entity
@Table(name = "gw_jugador")
public class JugadorRankingEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "apodo")
    private String apodo;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @Column(name = "nivel")
    private Integer nivel;

    @Column(name = "victories")
    private Integer victorias;

    @Column(name = "defeats")
    private Integer derrotas;

    @Column(name = "ties")
    private Integer empates;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
