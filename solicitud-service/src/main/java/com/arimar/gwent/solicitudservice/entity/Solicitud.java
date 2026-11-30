package com.arimar.gwent.solicitudservice.entity;

import com.arimar.gwent.solicitudservice.domain.EstadoSolicitud;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "gw_solicitud")
public class Solicitud {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "jugador_creador_id", nullable = false)
    private UUID jugadorCreadorId;

    @Column(name = "jugador_oponente_id", nullable = false)
    private UUID jugadorOponenteId;

    @Column(name = "mazo_creador_id", nullable = false)
    private Long mazoCreadorId;

    @Column(name = "mazo_oponente_id")
    private Long mazoOponenteId;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", length = 15, nullable = false)
    private EstadoSolicitud estado;

    @Column(name = "partida_id")
    private Long partidaId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_at", nullable = false)
    private LocalDateTime modifiedAt;

    @PrePersist
    private void prePersist() {
        createdAt = LocalDateTime.now();
        modifiedAt = LocalDateTime.now();
    }

    @PreUpdate
    private void preUpdate() {
        modifiedAt = LocalDateTime.now();
    }
}
