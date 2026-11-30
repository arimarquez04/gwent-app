package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.client.JugadorServiceClient;
import com.arimar.gwent.ingameservice.domain.enums.*;
import com.arimar.gwent.ingameservice.dto.*;
import com.arimar.gwent.ingameservice.entity.*;
import com.arimar.gwent.ingameservice.repository.MazoRepository;
import com.arimar.gwent.ingameservice.repository.PartidaRepository;
import com.arimar.gwent.ingameservice.repository.RondaRepository;
import com.arimar.gwent.ingameservice.support.MesaEnMemoria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static com.arimar.gwent.ingameservice.domain.enums.FilaCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.ZonaCarta.*;
import static com.arimar.gwent.ingameservice.support.GameAsserts.assertStatus;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.CONFLICT;

/**
 * Plan de tests de partidas, §5.9 (ES-01 a ES-12): partidas completas.
 *
 * <p>Todo es real ({@link PartidaService}, {@link HabilidadService}, {@link LiderService},
 * {@link CartaPartidaStateMachine}) sobre la {@link MesaEnMemoria}; solo se mockean los repositorios de
 * partida, ronda y mazo y el cliente HTTP. Cada acción pasa por los métodos públicos, como lo haría el BFF,
 * y después de cada una se comprueban los invariantes de §5.9.
 *
 * <p>Para que los guiones sean deterministas: se fija quién arranca después del mulligan, y los mazos de
 * hasta 10 cartas entran enteros en la mano.
 */
@DisplayName("Escenarios: partidas completas")
class PartidaEscenariosTest {

    private final MesaEnMemoria mesa = new MesaEnMemoria();
    private final PartidaRepository partidaRepo = mock(PartidaRepository.class);
    private final RondaRepository rondaRepo = mock(RondaRepository.class);
    private final MazoRepository mazoRepo = mock(MazoRepository.class);
    private final JugadorServiceClient jugadorClient = mock(JugadorServiceClient.class);
    private final CartaPartidaStateMachine sm = new CartaPartidaStateMachine();
    private final Random random = new Random(42);
    private final HabilidadService habilidades = new HabilidadService(mesa.repo, sm, random);
    private final LiderService lideres = new LiderService(mesa.repo, sm, habilidades, random);
    private final PartidaService service = new PartidaService(partidaRepo, mesa.repo, rondaRepo, mazoRepo,
            sm, habilidades, lideres, new ResultadoPartidaNotifier(jugadorClient, partidaRepo), mock(MazoService.class), random);

    private final AtomicReference<Partida> actual = new AtomicReference<>();
    private Partida p;
    private int totalCartas;

    {
        when(partidaRepo.save(any())).thenAnswer(inv -> {
            Partida partida = inv.getArgument(0);
            if (partida.getId() == null) partida.setId(4242L);
            actual.set(partida);
            return partida;
        });
        when(partidaRepo.findById(any())).thenAnswer(inv -> Optional.ofNullable(actual.get()));
        when(rondaRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    // ==================== armado ====================

    private Mazo mazoDe(UUID jugador, HabilidadCarta liderHab, Object... cartasYCantidades) {
        Mazo m = mazo(jugador, liderHab == null ? null : lider(Faccion.NILFGAARD, liderHab));
        for (int i = 0; i < cartasYCantidades.length; i += 2) {
            conCartas(m, (CartaCatalogo) cartasYCantidades[i], (Integer) cartasYCantidades[i + 1]);
        }
        when(mazoRepo.findById(m.getId())).thenReturn(Optional.of(m));
        return m;
    }

    /** Crea la partida, hace los dos mulligans sin cambios y deja el primer turno a J1. */
    private void empezar(Mazo mazoJ1, Mazo mazoJ2) {
        CreatePartidaRequest req = new CreatePartidaRequest();
        req.setOponenteId(J2);
        req.setMazoId(mazoJ1.getId());
        req.setMazoOponenteId(mazoJ2.getId());
        service.createPartida(J1, req);
        p = actual.get();
        // createPartida guarda las cartas por el repositorio sin agregarlas a partida.getCartas(); en producción
        // la request siguiente recarga la partida y JPA trae la colección completa. Acá la instancia es la misma
        // toda la partida, así que se simula esa recarga (Buen clima, limpiar clima y barajar cementerios la leen).
        p.getCartas().addAll(mesa.todas());
        totalCartas = mesa.todas().size();
        service.mulligan(J1, p.getId(), new MulliganRequest());
        service.mulligan(J2, p.getId(), new MulliganRequest());
        p.setTurnoJugadorId(J1);
        invariantes();
    }

    // ==================== acciones ====================

    private CartaPartida deMano(UUID jugador, String nombre) {
        return mesa.en(p, jugador, MANO).stream()
                .filter(c -> c.getCartaCatalogo().getNombre().equals(nombre))
                .findFirst()
                .orElseThrow(() -> new AssertionError(nombre + " no está en la mano de " + jugador));
    }

    private PartidaDTO juega(UUID jugador, String nombre) {
        return juega(jugador, nombre, r -> { });
    }

    private PartidaDTO juega(UUID jugador, String nombre, Consumer<JugarCartaRequest> ajuste) {
        JugarCartaRequest req = new JugarCartaRequest();
        req.setCartaPartidaId(deMano(jugador, nombre).getId());
        ajuste.accept(req);
        PartidaDTO dto = service.jugarCarta(jugador, p.getId(), req);
        invariantes();
        return dto;
    }

    private void pasa(UUID jugador) {
        service.pasar(jugador, p.getId());
        invariantes();
    }

    private void usaLider(UUID jugador) {
        service.usarLider(jugador, p.getId(), null);
        invariantes();
    }

    private PartidaDTO vista(UUID jugador) {
        return service.getPartida(jugador, p.getId());
    }

    private Ronda ronda(int numero) {
        return p.getRondas().stream().filter(r -> r.getNumeroRonda() == numero).findFirst().orElseThrow();
    }

    // ==================== invariantes ====================

    private void invariantes() {
        List<CartaPartida> cartas = mesa.todas().stream()
                .filter(c -> c.getPartida().getId().equals(p.getId())).toList();
        assertThat(cartas.size()).as("total de cartas").isEqualTo(totalCartas);

        assertThat(cartas.stream().filter(c -> c.getZona() == CAMPO && c.getFilaEnCampo() == null
                        && c.getCartaCatalogo().getHabilidad() != TORMENTA_SKELLIGE).count())
                .as("cartas en CAMPO sin fila").isZero();

        assertThat(p.getVidasJugadorUno()).isBetween(0, 2);
        assertThat(p.getVidasJugadorDos()).isBetween(0, 2);
        assertThat(p.getRondaActual()).isBetween(0, 3);

        if (p.getEstado() == EstadoPartida.TERMINADA) {
            assertThat(p.getFinishedAt()).isNotNull();
            assertThat(p.getGanadorId() != null).as("ganador XOR empate").isNotEqualTo(p.isEmpate());
        }
    }

    // ==================== escenarios ====================

    @Test
    @DisplayName("ES-01 partida 2-0 solo con unidades: robo de 2 tras la ronda 1 y una sola notificación")
    void dosACero() {
        empezar(mazoDe(J1, null, unidad("Soldado", CUERPO_A_CUERPO, 5), 14),
                mazoDe(J2, null, unidad("Recluta", CUERPO_A_CUERPO, 2), 14));

        juega(J1, "Soldado");
        juega(J2, "Recluta");
        pasa(J1);
        pasa(J2);

        assertThat(ronda(1).getGanadorId()).isEqualTo(J1);
        assertThat(p.getTurnoJugadorId()).isEqualTo(J1);
        assertThat(mesa.en(p, J1, MANO)).hasSize(10 - 1 + 2);
        assertThat(mesa.en(p, J2, MANO)).hasSize(10 - 1 + 2);

        juega(J1, "Soldado");
        juega(J2, "Recluta");
        pasa(J1);
        pasa(J2);

        assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
        assertThat(p.getGanadorId()).isEqualTo(J1);
        assertThat(p.getRondas()).hasSize(2);
        verify(jugadorClient, times(1)).reportMatchResult(p.getId(), J1, J2, J1, false);
    }

    @Test
    @DisplayName("ES-02 1-1 y tercera ronda: robo de 2 y después de 1, turno al ganador de cada ronda")
    void unoAUnoYTercera() {
        empezar(mazoDe(J1, null, unidad("Soldado", CUERPO_A_CUERPO, 5), 14),
                mazoDe(J2, null, unidad("Recluta", CUERPO_A_CUERPO, 2), 14));

        juega(J1, "Soldado");
        pasa(J2);
        pasa(J1);
        assertThat(ronda(1).getGanadorId()).isEqualTo(J1);

        pasa(J1);
        juega(J2, "Recluta");
        pasa(J2);
        assertThat(ronda(2).getGanadorId()).isEqualTo(J2);
        assertThat(p.getTurnoJugadorId()).isEqualTo(J2);
        assertThat(mesa.en(p, J1, MANO)).hasSize(10 - 1 + 2 + 1);

        juega(J2, "Recluta");
        juega(J1, "Soldado");
        pasa(J2);
        pasa(J1);

        assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
        assertThat(p.getRondaActual()).isEqualTo(3);
        assertThat(p.getGanadorId()).isEqualTo(J1);
    }

    @Test
    @DisplayName("ES-03 dos rondas empatadas → empate de partida, notificado con empate = true")
    void dobleEmpate() {
        empezar(mazoDe(J1, null, unidad("Soldado", CUERPO_A_CUERPO, 5), 10),
                mazoDe(J2, null, unidad("Recluta", CUERPO_A_CUERPO, 5), 10));

        pasa(J1);
        pasa(J2);
        assertThat(ronda(1).isEmpate()).isTrue();

        p.setTurnoJugadorId(J1); // en empate el turno se sortea; se fija para el guion
        juega(J1, "Soldado");
        juega(J2, "Recluta");
        pasa(J1);
        pasa(J2);

        assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
        assertThat(p.isEmpate()).isTrue();
        verify(jugadorClient).reportMatchResult(p.getId(), J1, J2, null, true);
    }

    @Test
    @DisplayName("ES-04 el clima de J1 perjudica a J2 y el Buen clima lo limpia")
    void climaYBuenClima() {
        empezar(mazoDe(J1, null, clima("Escarcha", CUERPO_A_CUERPO), 1, especial("Buen clima", CLIMA_LIMPIO), 1,
                        unidad("Arquero", DISTANCIA, 3), 8),
                mazoDe(J2, null, unidad("Infante", CUERPO_A_CUERPO, 6), 10));

        juega(J1, "Arquero");
        juega(J2, "Infante");
        assertThat(vista(J2).getYo().getFuerzaTotal()).isEqualTo(6);

        juega(J1, "Escarcha");
        assertThat(vista(J2).getYo().getFuerzaTotal()).isEqualTo(1);
        assertThat(vista(J1).getClimaEnCampo()).hasSize(1);

        juega(J2, "Infante");
        juega(J1, "Buen clima");
        assertThat(vista(J2).getYo().getFuerzaTotal()).isEqualTo(12);
        assertThat(vista(J1).getClimaEnCampo()).isEmpty();
    }

    @Test
    @DisplayName("ES-05 espía + LIDER_DOUBLE_SPIES: el espía suma doble para su nuevo dueño al resolver")
    void espiaDobleEnLaRonda() {
        empezar(mazoDe(J1, LIDER_DOUBLE_SPIES, conHabilidad(unidad("Espía", ASEDIO, 4), ESPIA), 1,
                        unidad("Soldado", CUERPO_A_CUERPO, 1), 9),
                mazoDe(J2, null, unidad("Recluta", CUERPO_A_CUERPO, 1), 10));

        juega(J1, "Espía");      // pasa al campo de J2; J1 no tiene mazo, no roba
        pasa(J2);
        usaLider(J1);            // pasiva: queda activa; el rival ya pasó, J1 conserva el turno
        pasa(J1);

        assertThat(ronda(1).getPuntajeJugadorDos()).isEqualTo(8);
        assertThat(ronda(1).getGanadorId()).isEqualTo(J2);
    }

    @Test
    @DisplayName("ES-06 el Médico revive una unidad destruida por Scorch (CAMPO → CEMENTERIO → CAMPO)")
    void medicoTrasScorch() {
        empezar(mazoDe(J1, null, unidad("Gigante", CUERPO_A_CUERPO, 10), 1,
                        conHabilidad(unidad("Médica", DISTANCIA, 2), MEDICO), 1, unidad("Soldado", ASEDIO, 1), 8),
                mazoDe(J2, null, especial("Scorch", SCORCH), 1, unidad("Recluta", ASEDIO, 1), 9));

        juega(J1, "Gigante");
        juega(J2, "Scorch");
        CartaPartida gigante = mesa.en(p, J1, CEMENTERIO).stream()
                .filter(c -> c.getCartaCatalogo().getNombre().equals("Gigante")).findFirst().orElseThrow();

        juega(J1, "Médica", r -> r.setReviveCartaId(gigante.getId()));

        assertThat(gigante.getZona()).isEqualTo(CAMPO);
        assertThat(gigante.getFilaEnCampo()).isEqualTo(CUERPO_A_CUERPO);
        assertThat(vista(J1).getYo().getFuerzaTotal()).isEqualTo(12);
    }

    @Test
    @DisplayName("ES-07 MUSTER trae las copias del mazo y un Scorch las destruye a todas (regresión DT-20)")
    void musterYScorch() {
        CartaCatalogo grupo = conHabilidad(unidad("Grupo", CUERPO_A_CUERPO, 4), MUSTER);
        empezar(mazoDe(J1, null, grupo, 3, unidad("Soldado", ASEDIO, 1), 9),
                mazoDe(J2, null, especial("Scorch", SCORCH), 1, unidad("Recluta", ASEDIO, 1), 9));
        // Una copia en la mano y dos en el mazo, sin importar cómo salió el reparto.
        List<CartaPartida> grupos = mesa.todas().stream().filter(c -> c.getCartaCatalogo() == grupo).toList();
        for (int i = 0; i < 3; i++) {
            ZonaCarta destino = i == 0 ? MANO : MAZO;
            CartaPartida g = grupos.get(i);
            if (g.getZona() != destino) {
                CartaPartida cambio = mesa.en(p, J1, destino).stream()
                        .filter(c -> c.getCartaCatalogo() != grupo).findFirst().orElseThrow();
                cambio.setZona(g.getZona());
                g.setZona(destino);
            }
        }

        juega(J1, "Grupo");
        assertThat(grupos).allSatisfy(g -> assertThat(g.getZona()).isEqualTo(CAMPO));
        assertThat(vista(J1).getYo().getFuerzaTotal()).isEqualTo(12);

        juega(J2, "Scorch");
        assertThat(grupos).allSatisfy(g -> assertThat(g.getZona()).isEqualTo(CEMENTERIO));
    }

    @Test
    @DisplayName("ES-08 Mardroeme transforma al Berserker en cualquier orden (regresión DT-21)")
    void mardroemeYBerserker() {
        CartaCatalogo berserker = berserker("Berserker", CUERPO_A_CUERPO, 4, 14);
        empezar(mazoDe(J1, null, berserker, 2, especial("Mardroeme", MARDROEME), 1, unidad("Soldado", ASEDIO, 1), 7),
                mazoDe(J2, null, unidad("Recluta", ASEDIO, 1), 10));

        CartaPartida primero = deMano(J1, "Berserker");
        juega(J1, "Berserker");
        juega(J2, "Recluta");
        juega(J1, "Mardroeme", r -> r.setFila(CUERPO_A_CUERPO));
        assertThat(primero.isTransformado()).isTrue();

        juega(J2, "Recluta");
        CartaPartida segundo = deMano(J1, "Berserker");
        juega(J1, "Berserker");
        assertThat(segundo.isTransformado()).isTrue();
        assertThat(vista(J1).getYo().getTablero().getFuerzaCuerpoACuerpo()).isEqualTo(28);
    }

    @Test
    @DisplayName("ES-09 LIDER_CANCEL_LEADER frente a LIDER_DRAW_EXTRA: nadie roba extra y nadie usa el líder")
    void cancelContraDrawExtra() {
        empezar(mazoDe(J1, LIDER_DRAW_EXTRA, unidad("Soldado", CUERPO_A_CUERPO, 1), 14),
                mazoDe(J2, LIDER_CANCEL_LEADER, unidad("Recluta", CUERPO_A_CUERPO, 1), 14));

        assertThat(mesa.en(p, J1, MANO)).hasSize(10);
        assertStatus(() -> service.usarLider(J1, p.getId(), null), CONFLICT, "already used");
        p.setTurnoJugadorId(J2);
        assertStatus(() -> service.usarLider(J2, p.getId(), null), CONFLICT, "already used");
    }

    @Test
    @DisplayName("ES-10 LIDER_SHUFFLE_GRAVEYARDS en la ronda 2 devuelve los cementerios a los mazos")
    void barajarCementerios() {
        empezar(mazoDe(J1, LIDER_SHUFFLE_GRAVEYARDS, unidad("Soldado", CUERPO_A_CUERPO, 3), 10),
                mazoDe(J2, null, unidad("Recluta", CUERPO_A_CUERPO, 1), 10));

        juega(J1, "Soldado");
        juega(J2, "Recluta");
        juega(J1, "Soldado");
        pasa(J2);
        pasa(J1);
        assertThat(mesa.en(p, J1, CEMENTERIO)).hasSize(2);
        assertThat(mesa.en(p, J2, CEMENTERIO)).hasSize(1);

        usaLider(J1);

        assertThat(mesa.en(p, J1, CEMENTERIO)).isEmpty();
        assertThat(mesa.en(p, J2, CEMENTERIO)).isEmpty();
        assertThat(mesa.en(p, J1, MAZO)).hasSize(2);
        assertThat(mesa.en(p, J2, MAZO)).hasSize(1);
    }

    @Test
    @DisplayName("ES-11 la partida termina con usar-lider y se notifica una vez (regresión DT-10)")
    void terminaConUsarLider() {
        empezar(mazoDe(J1, LIDER_DOUBLE_CAC, unidad("Soldado", CUERPO_A_CUERPO, 1), 1),
                mazoDe(J2, null, unidad("Recluta", CUERPO_A_CUERPO, 5), 1));

        juega(J1, "Soldado");    // última carta de J1: paso automático
        juega(J2, "Recluta");    // última carta de J2: paso automático → ronda 1 para J2
        assertThat(ronda(1).getGanadorId()).isEqualTo(J2);

        pasa(J2);                // J2 empieza la ronda 2 y pasa
        usaLider(J1);            // J1 sin mano: paso automático → se resuelve 0-0, J1 llega a 0 vidas

        assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
        assertThat(p.getGanadorId()).isEqualTo(J2);
        verify(jugadorClient, times(1)).reportMatchResult(p.getId(), J1, J2, J2, false);
    }

    @Test
    @DisplayName("ES-13 un jugador abandona después de ganar la ronda 1: gana el rival y se notifica una vez (DT-12)")
    void abandonoAMitad() {
        empezar(mazoDe(J1, null, unidad("Soldado", CUERPO_A_CUERPO, 5), 14),
                mazoDe(J2, null, unidad("Recluta", CUERPO_A_CUERPO, 2), 14));
        juega(J1, "Soldado");
        pasa(J2);
        pasa(J1);
        assertThat(ronda(1).getGanadorId()).isEqualTo(J1);

        service.abandonar(J1, p.getId());
        invariantes();

        assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
        assertThat(p.getGanadorId()).isEqualTo(J2);
        assertThat(vista(J2).getAbandonadaPor()).isEqualTo(J1);
        verify(jugadorClient, times(1)).reportMatchResult(p.getId(), J1, J2, J2, false);
    }

    @Test
    @DisplayName("ES-12 jugadores sin cartas en mano ni mazo: la partida termina pasando, sin errores")
    void sinCartas() {
        empezar(mazoDe(J1, null, unidad("Soldado", CUERPO_A_CUERPO, 3), 1),
                mazoDe(J2, null, unidad("Recluta", CUERPO_A_CUERPO, 1), 1));

        juega(J1, "Soldado");
        juega(J2, "Recluta");
        assertThat(ronda(1).getGanadorId()).isEqualTo(J1);

        pasa(J1);
        pasa(J2);

        assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
        assertThat(p.getGanadorId()).isEqualTo(J1);
        assertThat(mesa.en(p, J1, MANO)).isEmpty();
    }
}
