package com.arimar.gwent.jugadorservice.domain.player;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Partida cuyo resultado ya se sumó a las estadísticas. Hace idempotente a POST /players/match-result:
 * ingame-service puede reenviar un resultado (reintentos, DT-11) sin que se cuente dos veces.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "gw_resultado_partida")
public class ResultadoPartidaEntity {

    @Id
    @Column(name = "partida_id")
    private Long partidaId;

    @Column(name = "registrado_at", nullable = false)
    private LocalDateTime registradoAt;

    public ResultadoPartidaEntity(Long partidaId) {
        this.partidaId = partidaId;
        this.registradoAt = LocalDateTime.now();
    }
}
