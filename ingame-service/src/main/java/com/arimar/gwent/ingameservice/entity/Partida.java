package com.arimar.gwent.ingameservice.entity;

import com.arimar.gwent.ingameservice.domain.enums.EstadoPartida;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@Entity
@Table(name = "gw_partida")
public class Partida {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "jugador_uno_id", nullable = false)
    private UUID jugadorUnoId;

    @Column(name = "jugador_dos_id", nullable = false)
    private UUID jugadorDosId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mazo_jugador_uno_id", nullable = false)
    private Mazo mazoJugadorUno;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mazo_jugador_dos_id", nullable = false)
    private Mazo mazoJugadorDos;

    /**
     * Líderes copiados del mazo al crear la partida (null = el mazo no tenía líder).
     * La partida nunca vuelve a leer el líder del mazo: si el jugador lo edita, la partida en curso no cambia (DT-15).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lider_jugador_uno_id")
    private CartaCatalogo liderJugadorUno;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lider_jugador_dos_id")
    private CartaCatalogo liderJugadorDos;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoPartida estado;

    @Column(nullable = false)
    private int rondaActual;

    @Column(name = "turno_jugador_id")
    private UUID turnoJugadorId;

    @Column(nullable = false)
    private int vidasJugadorUno;

    @Column(nullable = false)
    private int vidasJugadorDos;

    @Column(nullable = false)
    private boolean jugadorUnoPaso;

    @Column(nullable = false)
    private boolean jugadorDosPaso;

    @Column(nullable = false)
    private boolean jugadorUnoMulligan;

    @Column(nullable = false)
    private boolean jugadorDosMulligan;

    @Column(name = "ganador_id")
    private UUID ganadorId;

    /** Participante que abandonó la partida, o null si terminó jugándose (DT-12). El ganador es el otro. */
    @Column(name = "abandonada_por")
    private UUID abandonadaPor;

    @Column(nullable = false)
    private boolean empate;

    @Column(nullable = false, columnDefinition = "tinyint(1) not null default 0")
    private boolean liderUsadoJugadorUno;

    @Column(nullable = false, columnDefinition = "tinyint(1) not null default 0")
    private boolean liderUsadoJugadorDos;

    @Column(name = "cartas_reveladas_j1", length = 200)
    private String cartasReveladasJ1;

    @Column(name = "cartas_reveladas_j2", length = 200)
    private String cartasReveladasJ2;

    @OneToMany(mappedBy = "partida", cascade = CascadeType.ALL)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private List<CartaPartida> cartas = new ArrayList<>();

    @OneToMany(mappedBy = "partida", cascade = CascadeType.ALL)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private List<Ronda> rondas = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime finishedAt;

    /**
     * Estado del envío del resultado a jugador-service (DT-11): null = partida anterior a este mecanismo (no se
     * reintenta), false = pendiente, true = registrado. Se pone en false al terminar y en true cuando el envío funciona.
     */
    @Column(name = "resultado_notificado")
    private Boolean resultadoNotificado;

    /** Líder con el que juega este participante en esta partida, o null si no tiene. */
    public CartaCatalogo liderDe(UUID jugadorId) {
        return jugadorId.equals(jugadorUnoId) ? liderJugadorUno : liderJugadorDos;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
