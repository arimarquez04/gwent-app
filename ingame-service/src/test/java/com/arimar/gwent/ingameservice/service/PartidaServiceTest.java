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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Stream;

import static com.arimar.gwent.ingameservice.domain.enums.FilaCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta.*;
import static com.arimar.gwent.ingameservice.domain.enums.ZonaCarta.*;
import static com.arimar.gwent.ingameservice.support.GameAsserts.assertStatus;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.*;

/**
 * Plan de tests de partidas, §5.5 (PS-*).
 *
 * <p>{@link HabilidadService} es real dentro de un {@code spy}: la resolución de rondas y el DTO usan los
 * cálculos verdaderos, y los tests de orquestación pueden verificar o anular {@code procesarAlJugar}.
 * {@link LiderService} y {@link JugadorServiceClient} están mockeados.
 */
@DisplayName("PartidaService")
class PartidaServiceTest {

    private final MesaEnMemoria mesa = new MesaEnMemoria();
    private final PartidaRepository partidaRepo = mock(PartidaRepository.class);
    private final RondaRepository rondaRepo = mock(RondaRepository.class);
    private final MazoRepository mazoRepo = mock(MazoRepository.class);
    private final CartaPartidaStateMachine sm = new CartaPartidaStateMachine();
    private final HabilidadService habilidadService = spy(new HabilidadService(mesa.repo, sm, new Random(42)));
    private final LiderService liderService = mock(LiderService.class);
    private final JugadorServiceClient jugadorClient = mock(JugadorServiceClient.class);
    private final MazoService mazoService = mock(MazoService.class); // problemaParaJugar → Optional.empty() por defecto

    private final PartidaService service = nuevoServicio(new Random(42));

    {
        when(partidaRepo.save(any())).thenAnswer(inv -> {
            Partida p = inv.getArgument(0);
            if (p.getId() == null) p.setId(900L);
            return p;
        });
        when(rondaRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private PartidaService nuevoServicio(Random random) {
        return new PartidaService(partidaRepo, mesa.repo, rondaRepo, mazoRepo, sm,
                habilidadService, liderService, new ResultadoPartidaNotifier(jugadorClient, partidaRepo), mazoService, random);
    }

    // ==================== helpers ====================

    private Partida registrar(Partida p) {
        when(partidaRepo.findById(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    /** EN_CURSO, ronda 1, 2 vidas cada uno, turno de J1, sin líderes. */
    private Partida enJuego() {
        return registrar(partidaEnCurso());
    }

    private Partida enJuego(HabilidadCarta liderJ1, HabilidadCarta liderJ2) {
        return registrar(partidaEnCurso(
                mazo(J1, liderJ1 == null ? null : lider(Faccion.NILFGAARD, liderJ1)),
                mazo(J2, liderJ2 == null ? null : lider(Faccion.MONSTRUOS, liderJ2))));
    }

    private Partida enMulligan() {
        Partida p = enJuego();
        p.setEstado(EstadoPartida.MULLIGAN);
        p.setRondaActual(0);
        p.setJugadorUnoMulligan(false);
        p.setJugadorDosMulligan(false);
        return p;
    }

    private CartaPartida enMano(Partida p, UUID jugador, CartaCatalogo cat) {
        return mesa.poner(p, jugador, cat, MANO, null);
    }

    private CartaPartida enCampo(Partida p, UUID jugador, CartaCatalogo cat, FilaCarta fila) {
        return mesa.poner(p, jugador, cat, CAMPO, fila);
    }

    private CartaPartida relleno(Partida p, UUID jugador) {
        return enMano(p, jugador, unidad("Relleno", ASEDIO, 1));
    }

    private static JugarCartaRequest req(CartaPartida cp) {
        return req(cp, null);
    }

    private static JugarCartaRequest req(CartaPartida cp, FilaCarta fila) {
        JugarCartaRequest r = new JugarCartaRequest();
        r.setCartaPartidaId(cp.getId());
        r.setFila(fila);
        return r;
    }

    private static MulliganRequest mulligan(CartaPartida... cartas) {
        MulliganRequest r = new MulliganRequest();
        r.setCartaPartidaIds(new ArrayList<>(Arrays.stream(cartas).map(CartaPartida::getId).toList()));
        return r;
    }

    private void noHaceNadaAlJugar() {
        doNothing().when(habilidadService).procesarAlJugar(any(), any(), any(), any());
    }

    /** J2 ya pasó y J1 pasa: dispara la resolución de la ronda. */
    private PartidaDTO resolverRonda(Partida p) {
        p.setTurnoJugadorId(J1);
        p.setJugadorDosPaso(true);
        return service.pasar(J1, p.getId());
    }

    private static Ronda ultimaRonda(Partida p) {
        return p.getRondas().get(p.getRondas().size() - 1);
    }

    // ==================== createPartida ====================

    @Nested
    @DisplayName("createPartida")
    class Crear {

        private final CartaCatalogo a = unidad("A", CUERPO_A_CUERPO, 3);
        private final CartaCatalogo b = unidad("B", DISTANCIA, 4);

        private Mazo mazoCompleto(UUID jugador, HabilidadCarta habLider) {
            Mazo m = mazo(jugador, habLider == null ? null : lider(Faccion.NILFGAARD, habLider));
            conCartas(m, a, 3);
            conCartas(m, b, 9);
            conCartas(m, lider(Faccion.NILFGAARD, LIDER_CLEAR_WEATHER), 1); // no debe instanciarse
            when(mazoRepo.findById(m.getId())).thenReturn(Optional.of(m));
            return m;
        }

        private CreatePartidaRequest request(Mazo propio, Mazo rival) {
            CreatePartidaRequest r = new CreatePartidaRequest();
            r.setOponenteId(J2);
            r.setMazoId(propio.getId());
            r.setMazoOponenteId(rival.getId());
            return r;
        }

        @Test
        @DisplayName("PS-C01 camino feliz: MULLIGAN, ronda 0, 2 vidas, J1 = actor, turno sorteado")
        void caminoFeliz() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);

            PartidaDTO dto = service.createPartida(J1, request(m1, m2));

            assertThat(dto.getEstado()).isEqualTo(EstadoPartida.MULLIGAN);
            assertThat(dto.getRondaActual()).isZero();
            assertThat(dto.getYo().getJugadorId()).isEqualTo(J1);
            assertThat(dto.getYo().getVidas()).isEqualTo(2);
            assertThat(dto.getOponente().getVidas()).isEqualTo(2);
            assertThat(dto.getOponente().getJugadorId()).isEqualTo(J2);
        }

        @Test
        @DisplayName("PS-C02 reparto: 10 en mano, resto en mazo, copias instanciadas, sin cartas LIDER")
        void reparto() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);

            service.createPartida(J1, request(m1, m2));

            for (UUID j : List.of(J1, J2)) {
                assertThat(mesa.en(j, MANO)).hasSize(10);
                assertThat(mesa.en(j, MAZO)).hasSize(2);
            }
            assertThat(mesa.todas()).hasSize(24)
                    .noneMatch(c -> c.getCartaCatalogo().getTipo() == TipoCarta.LIDER);
            assertThat(mesa.todas()).filteredOn(c -> c.getJugadorId().equals(J1) && c.getCartaCatalogo() == a)
                    .hasSize(3);
        }

        @Test
        @DisplayName("PS-C03 mazo con menos de 10 cartas: todas a la mano, sin error")
        void mazoChico() {
            Mazo m1 = mazo(J1, null);
            conCartas(m1, a, 6);
            when(mazoRepo.findById(m1.getId())).thenReturn(Optional.of(m1));
            Mazo m2 = mazoCompleto(J2, null);

            service.createPartida(J1, request(m1, m2));

            assertThat(mesa.en(J1, MANO)).hasSize(6);
            assertThat(mesa.en(J1, MAZO)).isEmpty();
        }

        @Test
        @DisplayName("PS-C04 contra sí mismo → 422 y no se guarda nada")
        void contraSiMismo() {
            Mazo m1 = mazoCompleto(J1, null);
            CreatePartidaRequest r = request(m1, m1);
            r.setOponenteId(J1);

            assertStatus(() -> service.createPartida(J1, r), UNPROCESSABLE_ENTITY, "against yourself");
            verify(partidaRepo, never()).save(any());
        }

        @Test
        @DisplayName("PS-C05 mazo propio inexistente → 404")
        void mazoPropioInexistente() {
            Mazo m2 = mazoCompleto(J2, null);
            CreatePartidaRequest r = request(m2, m2);
            r.setMazoId(424242L);

            assertStatus(() -> service.createPartida(J1, r), NOT_FOUND, "Deck not found");
        }

        @Test
        @DisplayName("PS-C06 mazo propio de otro jugador → 404 con el mismo mensaje")
        void mazoPropioAjeno() {
            Mazo ajeno = mazoCompleto(AJENO, null);
            Mazo m2 = mazoCompleto(J2, null);

            assertStatus(() -> service.createPartida(J1, request(ajeno, m2)), NOT_FOUND, "Deck not found");
        }

        @Test
        @DisplayName("PS-C07 mazo propio inactivo → 422")
        void mazoPropioInactivo() {
            Mazo m1 = mazoCompleto(J1, null);
            m1.setEstado(EstadoMazo.INACTIVO);
            Mazo m2 = mazoCompleto(J2, null);

            assertStatus(() -> service.createPartida(J1, request(m1, m2)), UNPROCESSABLE_ENTITY, "Deck is not active");
        }

        @Test
        @DisplayName("PS-C07b mazo propio o rival archivado (DT-16) → 404")
        void mazoArchivado() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);
            m1.setDeletedAt(java.time.LocalDateTime.now());
            assertStatus(() -> service.createPartida(J1, request(m1, m2)), NOT_FOUND, "Deck not found");

            m1.setDeletedAt(null);
            m2.setDeletedAt(java.time.LocalDateTime.now());
            assertStatus(() -> service.createPartida(J1, request(m1, m2)), NOT_FOUND, "Opponent deck not found");
        }

        @Test
        @DisplayName("PS-C07c mazo propio que no se puede jugar (DT-14) → 422 con el motivo")
        void mazoPropioNoJugable() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);
            when(mazoService.problemaParaJugar(m1)).thenReturn(Optional.of("card 'A' has 3 copies in the deck but you own 1"));

            assertStatus(() -> service.createPartida(J1, request(m1, m2)), UNPROCESSABLE_ENTITY,
                    "Deck is not playable: card 'A' has 3 copies");
            verify(partidaRepo, never()).save(any());
        }

        @Test
        @DisplayName("PS-C10b mazo rival que no se puede jugar (DT-14) → 422")
        void mazoRivalNoJugable() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);
            when(mazoService.problemaParaJugar(m2)).thenReturn(Optional.of("needs at least 10 unit cards (has 4)"));

            assertStatus(() -> service.createPartida(J1, request(m1, m2)), UNPROCESSABLE_ENTITY,
                    "Opponent deck is not playable: needs at least 10");
        }

        @Test
        @DisplayName("PS-C08 mazo rival inexistente → 404")
        void mazoRivalInexistente() {
            Mazo m1 = mazoCompleto(J1, null);
            CreatePartidaRequest r = request(m1, m1);
            r.setMazoOponenteId(434343L);

            assertStatus(() -> service.createPartida(J1, r), NOT_FOUND, "Opponent deck not found");
        }

        @Test
        @DisplayName("PS-C09 mazo rival que no es del oponente → 404")
        void mazoRivalAjeno() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo ajeno = mazoCompleto(AJENO, null);

            assertStatus(() -> service.createPartida(J1, request(m1, ajeno)), NOT_FOUND, "Opponent deck not found");
        }

        @Test
        @DisplayName("PS-C10 mazo rival inactivo → 422")
        void mazoRivalInactivo() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);
            m2.setEstado(EstadoMazo.INACTIVO);

            assertStatus(() -> service.createPartida(J1, request(m1, m2)), UNPROCESSABLE_ENTITY, "Opponent deck is not active");
        }

        @Test
        @DisplayName("PS-C11 el actor ya tiene una partida activa → 409")
        void actorConPartidaActiva() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);
            when(partidaRepo.findActiveByJugadorId(EstadoPartida.TERMINADA, J1)).thenReturn(List.of(new Partida()));

            assertStatus(() -> service.createPartida(J1, request(m1, m2)), CONFLICT, "You already have an active match");
        }

        @Test
        @DisplayName("PS-C12 el oponente ya tiene una partida activa → 409")
        void oponenteConPartidaActiva() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);
            when(partidaRepo.findActiveByJugadorId(EstadoPartida.TERMINADA, J2)).thenReturn(List.of(new Partida()));

            assertStatus(() -> service.createPartida(J1, request(m1, m2)), CONFLICT, "Opponent already has an active match");
        }

        @Test
        @DisplayName("PS-C13 con mazo inválido y partida activa, gana el error del mazo")
        void ordenDeValidaciones() {
            Mazo m1 = mazoCompleto(J1, null);
            m1.setEstado(EstadoMazo.INACTIVO);
            Mazo m2 = mazoCompleto(J2, null);
            when(partidaRepo.findActiveByJugadorId(any(), any())).thenReturn(List.of(new Partida()));

            assertStatus(() -> service.createPartida(J1, request(m1, m2)), UNPROCESSABLE_ENTITY, "Deck is not active");
        }

        @Test
        @DisplayName("PS-C14 busca partidas activas como 'estado distinto de TERMINADA'")
        void consultaPartidasActivas() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);

            service.createPartida(J1, request(m1, m2));

            verify(partidaRepo).findActiveByJugadorId(eq(EstadoPartida.TERMINADA), eq(J1));
            verify(partidaRepo).findActiveByJugadorId(eq(EstadoPartida.TERMINADA), eq(J2));
        }

        @Test
        @DisplayName("PS-C15 si J1 tiene LIDER_CANCEL_LEADER, ambos líderes quedan bloqueados")
        void cancelLeaderJ1() {
            Mazo m1 = mazoCompleto(J1, LIDER_CANCEL_LEADER);
            Mazo m2 = mazoCompleto(J2, LIDER_DOUBLE_CAC);

            PartidaDTO dto = service.createPartida(J1, request(m1, m2));

            assertThat(dto.getYo().isLiderUsado()).isTrue();
            assertThat(dto.getOponente().isLiderUsado()).isTrue();
        }

        @Test
        @DisplayName("PS-C16 si solo J2 tiene LIDER_CANCEL_LEADER, también se bloquean ambos")
        void cancelLeaderJ2() {
            Mazo m1 = mazoCompleto(J1, LIDER_DOUBLE_CAC);
            Mazo m2 = mazoCompleto(J2, LIDER_CANCEL_LEADER);

            PartidaDTO dto = service.createPartida(J1, request(m1, m2));

            assertThat(dto.getYo().isLiderUsado()).isTrue();
            assertThat(dto.getOponente().isLiderUsado()).isTrue();
        }

        @Test
        @DisplayName("PS-C17 sin líderes no falla y no bloquea nada")
        void sinLideres() {
            PartidaDTO dto = service.createPartida(J1, request(mazoCompleto(J1, null), mazoCompleto(J2, null)));

            assertThat(dto.getYo().isLiderUsado()).isFalse();
            assertThat(dto.getYo().getLider()).isNull();
        }

        @Test
        @DisplayName("PS-C18 el turno inicial es determinista con la misma semilla")
        void turnoDeterminista() {
            Mazo m1 = mazoCompleto(J1, null);
            Mazo m2 = mazoCompleto(J2, null);
            List<Boolean> turnos = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                turnos.add(nuevoServicio(new Random(7)).createPartida(J1, request(m1, m2)).isEsMiTurno());
            }

            assertThat(turnos.get(0)).isEqualTo(turnos.get(1));
        }

        @Test
        @DisplayName("PS-C20 copia en la partida el líder de cada mazo")
        void copiaLideres() {
            Mazo m1 = mazoCompleto(J1, LIDER_DOUBLE_CAC);
            Mazo m2 = mazoCompleto(J2, null);

            service.createPartida(J1, request(m1, m2));

            verify(partidaRepo).save(argThat(p -> p.getLiderJugadorUno() == m1.getLider() && p.getLiderJugadorDos() == null));
        }

        @Test
        @DisplayName("Antes de crear la partida reintenta los resultados pendientes de ambos jugadores (DT-11)")
        void reintentaPendientesAlCrear() {
            service.createPartida(J1, request(mazoCompleto(J1, null), mazoCompleto(J2, null)));

            verify(partidaRepo).findPendientesDeNotificar(EstadoPartida.TERMINADA, J1);
            verify(partidaRepo).findPendientesDeNotificar(EstadoPartida.TERMINADA, J2);
        }

        @Test
        @DisplayName("PS-C19 el DTO devuelto oculta la mano rival")
        void dtoDeCreacion() {
            PartidaDTO dto = service.createPartida(J1, request(mazoCompleto(J1, null), mazoCompleto(J2, null)));

            assertThat(dto.getYo().getMano()).hasSize(10);
            assertThat(dto.getOponente().getMano()).isNull();
            assertThat(dto.getOponente().getManoCount()).isEqualTo(10);
            assertThat(dto.getYo().getMazoCount()).isEqualTo(2);
        }
    }

    // ==================== getPartida ====================

    @Nested
    @DisplayName("getPartida")
    class Consultar {

        @Test
        @DisplayName("PS-G01 cada participante la ve desde su perspectiva")
        void perspectiva() {
            Partida p = enJuego();

            assertThat(service.getPartida(J1, p.getId()).getYo().getJugadorId()).isEqualTo(J1);
            assertThat(service.getPartida(J2, p.getId()).getYo().getJugadorId()).isEqualTo(J2);
        }

        @Test
        @DisplayName("PS-G02 un no participante recibe 404, igual que si no existiera")
        void noParticipante() {
            Partida p = enJuego();

            assertStatus(() -> service.getPartida(AJENO, p.getId()), NOT_FOUND, "Match not found");
        }

        @Test
        @DisplayName("PS-G03 partida inexistente → 404")
        void inexistente() {
            assertStatus(() -> service.getPartida(J1, 777L), NOT_FOUND, "Match not found");
        }

        @Test
        @DisplayName("PS-G04 getPartidaActiva devuelve la partida no terminada del jugador, desde su perspectiva")
        void activa() {
            Partida p = enJuego();
            when(partidaRepo.findActiveByJugadorId(EstadoPartida.TERMINADA, J2)).thenReturn(List.of(p));

            PartidaDTO dto = service.getPartidaActiva(J2);

            assertThat(dto.getId()).isEqualTo(p.getId());
            assertThat(dto.getYo().getJugadorId()).isEqualTo(J2);
        }

        @Test
        @DisplayName("PS-G05 getPartidaActiva sin partida en curso → 404")
        void sinActiva() {
            assertStatus(() -> service.getPartidaActiva(J1), NOT_FOUND, "No active match");
        }
    }

    // ==================== mulligan ====================

    @Nested
    @DisplayName("mulligan")
    class Mulligan {

        private final Partida p = enMulligan();
        private final List<CartaPartida> mano = List.of(
                enMano(p, J1, unidad("M1", CUERPO_A_CUERPO, 1)),
                enMano(p, J1, unidad("M2", CUERPO_A_CUERPO, 2)),
                enMano(p, J1, unidad("M3", CUERPO_A_CUERPO, 3)));
        private final List<CartaPartida> mazoJ1 = mesa.llenarMazo(p, J1, unidad("Z", DISTANCIA, 5), 4);

        @Test
        @DisplayName("PS-M01 lista vacía: la mano no cambia, queda hecho y sigue en MULLIGAN")
        void listaVacia() {
            service.mulligan(J1, p.getId(), new MulliganRequest());

            assertThat(mesa.en(J1, MANO)).containsExactlyInAnyOrderElementsOf(mano);
            assertThat(p.isJugadorUnoMulligan()).isTrue();
            assertThat(p.getEstado()).isEqualTo(EstadoPartida.MULLIGAN);
        }

        @Test
        @DisplayName("PS-M02 cambiar 2: la mano sigue con 3 y el total de cartas no cambia")
        void cambiarDos() {
            service.mulligan(J1, p.getId(), mulligan(mano.get(0), mano.get(1)));

            assertThat(mesa.en(J1, MANO)).hasSize(3).contains(mano.get(2));
            assertThat(mesa.en(J1, MAZO)).hasSize(4);
        }

        @Test
        @DisplayName("PS-M03 cambiar 3 → 422 y nada cambia")
        void cambiarTres() {
            assertStatus(() -> service.mulligan(J1, p.getId(), mulligan(mano.toArray(CartaPartida[]::new))),
                    UNPROCESSABLE_ENTITY, "at most 2");
            assertThat(mesa.en(J1, MANO)).containsExactlyInAnyOrderElementsOf(mano);
        }

        @Test
        @DisplayName("PS-M04 una carta que no está en la mano → 422")
        void noEstaEnLaMano() {
            assertStatus(() -> service.mulligan(J1, p.getId(), mulligan(mazoJ1.get(0))),
                    UNPROCESSABLE_ENTITY, "is not in your hand");
        }

        // En el test no hay rollback: solo se comprueba la excepción.
        @Test
        @DisplayName("PS-M05 el mismo id dos veces → 422 (la segunda vez ya no está en la mano)")
        void idRepetido() {
            assertStatus(() -> service.mulligan(J1, p.getId(), mulligan(mano.get(0), mano.get(0))),
                    UNPROCESSABLE_ENTITY, "is not in your hand");
        }

        @Test
        @DisplayName("PS-M06 segundo mulligan del mismo jugador → 409")
        void segundoMulligan() {
            service.mulligan(J1, p.getId(), new MulliganRequest());

            assertStatus(() -> service.mulligan(J1, p.getId(), new MulliganRequest()), CONFLICT, "already completed");
        }

        @Test
        @DisplayName("PS-M07 partida EN_CURSO → 409")
        void enCurso() {
            p.setEstado(EstadoPartida.EN_CURSO);

            assertStatus(() -> service.mulligan(J1, p.getId(), new MulliganRequest()), CONFLICT, "not in mulligan phase");
        }

        @Test
        @DisplayName("PS-M08 no participante → 404")
        void noParticipante() {
            assertStatus(() -> service.mulligan(AJENO, p.getId(), new MulliganRequest()), NOT_FOUND, "Match not found");
        }

        @Test
        @DisplayName("PS-M09/M10 el primero deja la partida en MULLIGAN; el segundo la pasa a EN_CURSO, ronda 1")
        void transicionAEnCurso() {
            service.mulligan(J1, p.getId(), new MulliganRequest());
            assertThat(p.getEstado()).isEqualTo(EstadoPartida.MULLIGAN);
            assertThat(p.getRondaActual()).isZero();

            service.mulligan(J2, p.getId(), new MulliganRequest());
            assertThat(p.getEstado()).isEqualTo(EstadoPartida.EN_CURSO);
            assertThat(p.getRondaActual()).isEqualTo(1);
        }

        @Test
        @DisplayName("PS-M11 con el mazo vacío, la carta devuelta vuelve a salir")
        void mazoVacio() {
            Partida vacia = enMulligan();
            CartaPartida unica = enMano(vacia, J1, unidad("Única", ASEDIO, 1));

            service.mulligan(J1, vacia.getId(), mulligan(unica));

            assertThat(unica.getZona()).isEqualTo(MANO);
        }

        @Test
        @DisplayName("PS-M12 al pasar a EN_CURSO, LIDER_DRAW_EXTRA de J1 roba 1 y marca el líder")
        void drawExtra() {
            Partida conLider = enJuego(LIDER_DRAW_EXTRA, null);
            conLider.setEstado(EstadoPartida.MULLIGAN);
            conLider.setJugadorUnoMulligan(false);
            conLider.setJugadorDosMulligan(true);
            mesa.llenarMazo(conLider, J1, unidad("Z", ASEDIO, 1), 3);

            service.mulligan(J1, conLider.getId(), new MulliganRequest());

            verify(habilidadService).robarCartas(conLider, J1, 1);
            assertThat(conLider.isLiderUsadoJugadorUno()).isTrue();
            assertThat(mesa.en(conLider, J1, MANO).size()).isEqualTo(1);
        }

        @Test
        @DisplayName("PS-M13 si ambos tienen LIDER_DRAW_EXTRA, roban los dos")
        void drawExtraAmbos() {
            Partida conLider = enJuego(LIDER_DRAW_EXTRA, LIDER_DRAW_EXTRA);
            conLider.setEstado(EstadoPartida.MULLIGAN);
            conLider.setJugadorUnoMulligan(true);
            conLider.setJugadorDosMulligan(false);

            service.mulligan(J2, conLider.getId(), new MulliganRequest());

            verify(habilidadService).robarCartas(conLider, J1, 1);
            verify(habilidadService).robarCartas(conLider, J2, 1);
            assertThat(conLider.isLiderUsadoJugadorUno()).isTrue();
            assertThat(conLider.isLiderUsadoJugadorDos()).isTrue();
        }

        @Test
        @DisplayName("PS-M14 LIDER_DRAW_EXTRA ya bloqueado (por CANCEL_LEADER) no roba")
        void drawExtraBloqueado() {
            Partida conLider = enJuego(LIDER_DRAW_EXTRA, LIDER_CANCEL_LEADER);
            conLider.setEstado(EstadoPartida.MULLIGAN);
            conLider.setJugadorUnoMulligan(false);
            conLider.setJugadorDosMulligan(true);
            conLider.setLiderUsadoJugadorUno(true);
            conLider.setLiderUsadoJugadorDos(true);

            service.mulligan(J1, conLider.getId(), new MulliganRequest());

            verify(habilidadService, never()).robarCartas(any(), any(), anyInt());
        }

        @Test
        @DisplayName("PS-M15 no exige turno: el jugador sin turno puede hacer mulligan")
        void sinTurno() {
            p.setTurnoJugadorId(J2);

            assertThatCode(() -> service.mulligan(J1, p.getId(), new MulliganRequest())).doesNotThrowAnyException();
        }

        // Regresión DT-19: antes fallaba (ver docs/deuda-tecnica.md#dt-19).
        @Test
        @DisplayName("PS-M16 cartaPartidaIds null se trata como lista vacía")
        void listaNull() {
            MulliganRequest r = new MulliganRequest();
            r.setCartaPartidaIds(null);

            assertThatCode(() -> service.mulligan(J1, p.getId(), r)).doesNotThrowAnyException();
        }
    }

    // ==================== jugarCarta ====================

    @Nested
    @DisplayName("jugarCarta — flujo y turno")
    class JugarFlujo {

        private final Partida p = enJuego();
        private final CartaPartida soldado = enMano(p, J1, unidad("Soldado", CUERPO_A_CUERPO, 5));
        private final CartaPartida otra = relleno(p, J1);

        @Test
        @DisplayName("PS-J01 la carta va al campo en su fila, se procesa la habilidad y el turno pasa al rival")
        void caminoFeliz() {
            JugarCartaRequest r = req(soldado);

            PartidaDTO dto = service.jugarCarta(J1, p.getId(), r);

            assertThat(soldado.getZona()).isEqualTo(CAMPO);
            assertThat(soldado.getFilaEnCampo()).isEqualTo(CUERPO_A_CUERPO);
            verify(habilidadService).procesarAlJugar(soldado, p, J1, r);
            assertThat(p.getTurnoJugadorId()).isEqualTo(J2);
            assertThat(dto.isEsMiTurno()).isFalse();
            verify(partidaRepo).save(p);
        }

        @Test
        @DisplayName("PS-J02 si el rival ya pasó, el turno sigue en el actor")
        void rivalPaso() {
            p.setJugadorDosPaso(true);

            service.jugarCarta(J1, p.getId(), req(soldado));

            assertThat(p.getTurnoJugadorId()).isEqualTo(J1);
        }

        @Test
        @DisplayName("PS-J03 con la última carta de la mano, paso automático y turno al rival")
        void pasoAutomatico() {
            service.jugarCarta(J1, p.getId(), req(otra));
            p.setTurnoJugadorId(J1);

            service.jugarCarta(J1, p.getId(), req(soldado));

            assertThat(p.isJugadorUnoPaso()).isTrue();
            assertThat(p.getTurnoJugadorId()).isEqualTo(J2);
            assertThat(p.getRondas()).isEmpty();
        }

        @Test
        @DisplayName("PS-J04 última carta con el rival ya pasado → se resuelve la ronda en la misma llamada")
        void ultimaCartaResuelve() {
            otra.setZona(CEMENTERIO);
            p.setJugadorDosPaso(true);

            service.jugarCarta(J1, p.getId(), req(soldado));

            assertThat(p.getRondas()).hasSize(1);
            assertThat(p.getRondaActual()).isEqualTo(2);
        }

        @Test
        @DisplayName("PS-J05 fuera de turno → 409")
        void fueraDeTurno() {
            p.setTurnoJugadorId(J2);

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(soldado)), CONFLICT, "It is not your turn");
        }

        @ParameterizedTest(name = "PS-J06 partida en {0} → 409")
        @EnumSource(value = EstadoPartida.class, names = {"MULLIGAN", "TERMINADA"})
        void noEnCurso(EstadoPartida estado) {
            p.setEstado(estado);

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(soldado)), CONFLICT, "not in progress");
        }

        @Test
        @DisplayName("PS-J07 el actor ya pasó → 409")
        void yaPaso() {
            p.setJugadorUnoPaso(true);

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(soldado)), CONFLICT, "already passed");
        }

        @Test
        @DisplayName("PS-J07b no participante → 404")
        void noParticipante() {
            assertStatus(() -> service.jugarCarta(AJENO, p.getId(), req(soldado)), NOT_FOUND, "Match not found");
        }

        @Test
        @DisplayName("PS-J08 carta inexistente → 404")
        void cartaInexistente() {
            JugarCartaRequest r = new JugarCartaRequest();
            r.setCartaPartidaId(888_888L);

            assertStatus(() -> service.jugarCarta(J1, p.getId(), r), NOT_FOUND, "Card not found");
        }

        @Test
        @DisplayName("PS-J09 carta del rival → 422")
        void cartaDelRival() {
            CartaPartida delRival = enMano(p, J2, unidad("Rival", CUERPO_A_CUERPO, 5));

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(delRival)), UNPROCESSABLE_ENTITY, "does not belong to you");
        }

        @Test
        @DisplayName("PS-J09b carta de otra partida → 422")
        void cartaDeOtraPartida() {
            CartaPartida ajena = mesa.poner(partidaEnCurso(), J1, unidad("Ajena", CUERPO_A_CUERPO, 5), MANO, null);

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(ajena)), UNPROCESSABLE_ENTITY, "does not belong to you");
        }

        @ParameterizedTest(name = "PS-J10 carta en {0} → 422")
        @EnumSource(value = ZonaCarta.class, names = {"MAZO", "CAMPO", "CEMENTERIO"})
        void noEstaEnLaMano(ZonaCarta zona) {
            soldado.setZona(zona);

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(soldado)), UNPROCESSABLE_ENTITY, "not in your hand");
        }

        @Test
        @DisplayName("PS-J21 si procesarAlJugar falla, el error se propaga y la partida no se guarda")
        void habilidadFalla() {
            doThrow(new ResponseStatusException(UNPROCESSABLE_ENTITY, "boom"))
                    .when(habilidadService).procesarAlJugar(any(), any(), any(), any());

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(soldado)), UNPROCESSABLE_ENTITY, "boom");
            verify(partidaRepo, never()).save(any());
        }
    }

    @Nested
    @DisplayName("jugarCarta — tipos de carta y filas")
    class JugarTipos {

        private final Partida p = enJuego();

        {
            relleno(p, J1);
            noHaceNadaAlJugar();
        }

        static Stream<Arguments> jugables() {
            return Stream.of(
                    arguments("UNIDAD", unidad("Soldado", CUERPO_A_CUERPO, 5), null),
                    arguments("CLIMA", clima("Escarcha", CUERPO_A_CUERPO), null),
                    arguments("ESPECIAL DECOY", especial("Señuelo", DECOY), null),
                    arguments("ESPECIAL CLIMA_LIMPIO", especial("Buen clima", CLIMA_LIMPIO), null),
                    arguments("ESPECIAL SCORCH", especial("Scorch", SCORCH), null),
                    arguments("ESPECIAL MARDROEME", especial("Mardroeme", MARDROEME), ASEDIO),
                    arguments("ESPECIAL CUERNO", especial("Cuerno", CUERNO_DEL_COMANDANTE), DISTANCIA));
        }

        @ParameterizedTest(name = "PS-J11 {0} se puede jugar")
        @MethodSource("jugables")
        void jugables(String caso, CartaCatalogo cat, FilaCarta fila) {
            CartaPartida cp = enMano(p, J1, cat);

            service.jugarCarta(J1, p.getId(), req(cp, fila));

            assertThat(cp.getZona()).isEqualTo(CAMPO);
        }

        @Test
        @DisplayName("PS-J12 'Toque de Axii' (ESPECIAL, ESCUDO_IMPENETRABLE) → 422 (DT-04)")
        void toqueDeAxii() {
            CartaPartida axii = enMano(p, J1, especial("Toque de Axii", ESCUDO_IMPENETRABLE));

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(axii)), UNPROCESSABLE_ENTITY, "Only unit, climate");
        }

        @Test
        @DisplayName("PS-J13 una carta LIDER en la mano → 422")
        void cartaLider() {
            CartaPartida liderEnMano = enMano(p, J1, lider(Faccion.NILFGAARD, LIDER_CLEAR_WEATHER));

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(liderEnMano)), UNPROCESSABLE_ENTITY, "Only unit, climate");
        }

        @Test
        @DisplayName("PS-J14 AGIL: sin fila → 422; en ASEDIO → 422; en DISTANCIA → OK")
        void agil() {
            CartaPartida agil = enMano(p, J1, unidad("Ágil", AGIL, 4));

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(agil)), UNPROCESSABLE_ENTITY, "Agile cards require");
            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(agil, ASEDIO)), UNPROCESSABLE_ENTITY, "can only be placed");

            service.jugarCarta(J1, p.getId(), req(agil, DISTANCIA));
            assertThat(agil.getFilaEnCampo()).isEqualTo(DISTANCIA);
        }

        @Test
        @DisplayName("PS-J15 una unidad de fila fija ignora la fila del request")
        void filaFija() {
            CartaPartida asedio = enMano(p, J1, unidad("Catapulta", ASEDIO, 6));

            service.jugarCarta(J1, p.getId(), req(asedio, CUERPO_A_CUERPO));

            assertThat(asedio.getFilaEnCampo()).isEqualTo(ASEDIO);
        }

        @Test
        @DisplayName("PS-J16 un Cuerno sin fila o con AGIL → 422")
        void cuernoSinFila() {
            CartaPartida cuerno = enMano(p, J1, especial("Cuerno", CUERNO_DEL_COMANDANTE));

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(cuerno)), UNPROCESSABLE_ENTITY, "Slot lateral cards require");
            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(cuerno, AGIL)), UNPROCESSABLE_ENTITY, "Slot lateral cards require");
        }

        // Regresión DT-21: antes quedaba con filaEnCampo = null (la fila del catálogo es NULL en seed-data.sql).
        @Test
        @DisplayName("PS-J17 un Cuerno en una fila libre queda como slot lateral de esa fila")
        void cuernoEnSlot() {
            CartaPartida cuerno = enMano(p, J1, especial("Cuerno", CUERNO_DEL_COMANDANTE));

            service.jugarCarta(J1, p.getId(), req(cuerno, DISTANCIA));

            assertThat(cuerno.isEsSlotLateral()).isTrue();
            assertThat(cuerno.getFilaEnCampo()).isEqualTo(DISTANCIA);
        }

        @Test
        @DisplayName("PS-J18 slot lateral propio ocupado (por Mardroeme) → 422")
        void slotOcupado() {
            CartaPartida mardroeme = enCampo(p, J1, especial("Mardroeme", MARDROEME), DISTANCIA);
            mardroeme.setEsSlotLateral(true);
            CartaPartida cuerno = enMano(p, J1, especial("Cuerno", CUERNO_DEL_COMANDANTE));

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(cuerno, DISTANCIA)), UNPROCESSABLE_ENTITY, "slot lateral occupied");
        }

        @Test
        @DisplayName("PS-J19 el slot de esa fila ocupado por el rival no bloquea")
        void slotDelRival() {
            CartaPartida cuernoRival = enCampo(p, J2, especial("Cuerno", CUERNO_DEL_COMANDANTE), DISTANCIA);
            cuernoRival.setEsSlotLateral(true);
            CartaPartida cuerno = enMano(p, J1, especial("Cuerno", CUERNO_DEL_COMANDANTE));

            service.jugarCarta(J1, p.getId(), req(cuerno, DISTANCIA));

            assertThat(cuerno.getZona()).isEqualTo(CAMPO);
        }

        @ParameterizedTest(name = "PS-J20 {0} entra al campo sin fila antes de procesar la habilidad")
        @MethodSource("instantaneos")
        void instantaneosSinFila(String caso, CartaCatalogo cat) {
            CartaPartida cp = enMano(p, J1, cat);

            service.jugarCarta(J1, p.getId(), req(cp, CUERPO_A_CUERPO));

            assertThat(cp.getZona()).isEqualTo(CAMPO);
            assertThat(cp.getFilaEnCampo()).isNull();
        }

        static Stream<Arguments> instantaneos() {
            return Stream.of(
                    arguments("Señuelo", especial("Señuelo", DECOY)),
                    arguments("Buen clima", especial("Buen clima", CLIMA_LIMPIO)),
                    arguments("Scorch", especial("Scorch", SCORCH)));
        }
    }

    @Nested
    @DisplayName("Slot lateral de punta a punta (regresión DT-21)")
    class SlotLateralCompleto {

        private final Partida p = enJuego();

        {
            relleno(p, J1);
        }

        @Test
        @DisplayName("PS-J17b un Cuerno jugado dobla su fila al resolver la ronda")
        void cuernoDobla() {
            enCampo(p, J1, unidad("Cinco", DISTANCIA, 5), DISTANCIA);
            CartaPartida cuerno = enMano(p, J1, especial("Cuerno del Comandante", CUERNO_DEL_COMANDANTE));

            service.jugarCarta(J1, p.getId(), req(cuerno, DISTANCIA));
            p.setTurnoJugadorId(J1);
            resolverRonda(p);

            assertThat(ultimaRonda(p).getPuntajeJugadorUno()).isEqualTo(10);
        }

        @Test
        @DisplayName("PS-J17c una Mardroeme especial transforma al Berserker de su fila")
        void mardroemeTransforma() {
            CartaPartida berserker = enCampo(p, J1, berserker("Berserker", CUERPO_A_CUERPO, 4, 14), CUERPO_A_CUERPO);
            CartaPartida mardroeme = enMano(p, J1, especial("Mardroeme", MARDROEME));

            service.jugarCarta(J1, p.getId(), req(mardroeme, CUERPO_A_CUERPO));

            assertThat(berserker.isTransformado()).isTrue();
            assertThat(service.getPartida(J1, p.getId()).getYo().getTablero().getSlotLateralCuerpoACuerpo())
                    .isNotNull();
        }

        @Test
        @DisplayName("PS-J17d un segundo Cuerno en la misma fila se rechaza con 422")
        void segundoCuerno() {
            relleno(p, J1);
            CartaPartida primero = enMano(p, J1, especial("Cuerno del Comandante", CUERNO_DEL_COMANDANTE));
            CartaPartida segundo = enMano(p, J1, especial("Cuerno del Comandante", CUERNO_DEL_COMANDANTE));

            service.jugarCarta(J1, p.getId(), req(primero, ASEDIO));
            p.setTurnoJugadorId(J1);

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(segundo, ASEDIO)),
                    UNPROCESSABLE_ENTITY, "slot lateral occupied");
        }
    }

    @Nested
    @DisplayName("Notificación del resultado")
    class Notificacion {

        /** J2 con 1 vida y ya pasado; J1 con una sola carta: jugarla termina la partida. */
        private Partida aPuntoDeTerminar() {
            Partida p = enJuego();
            p.setRondaActual(2);
            p.setVidasJugadorDos(1);
            p.setJugadorDosPaso(true);
            return p;
        }

        @Test
        @DisplayName("PS-J22 si jugarCarta termina la partida, notifica una vez con el ganador")
        void notificaAlJugar() {
            Partida p = aPuntoDeTerminar();
            CartaPartida ultima = enMano(p, J1, unidad("Última", CUERPO_A_CUERPO, 5));

            service.jugarCarta(J1, p.getId(), req(ultima));

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            verify(jugadorClient, times(1)).reportMatchResult(p.getId(), J1, J2, J1, false);
        }

        @Test
        @DisplayName("PS-J23 si la partida no termina, no notifica")
        void noNotificaSiSigue() {
            Partida p = enJuego();
            CartaPartida carta = enMano(p, J1, unidad("Carta", CUERPO_A_CUERPO, 5));
            relleno(p, J1);

            service.jugarCarta(J1, p.getId(), req(carta));
            service.pasar(J2, p.getId());

            verifyNoInteractions(jugadorClient);
        }

        @Test
        @DisplayName("PS-J24 si la notificación falla, la jugada igual se completa")
        void notificacionFalla() {
            Partida p = aPuntoDeTerminar();
            CartaPartida ultima = enMano(p, J1, unidad("Última", CUERPO_A_CUERPO, 5));
            doThrow(new RuntimeException("jugador-service caído")).when(jugadorClient)
                    .reportMatchResult(any(), any(), any(), any(), anyBoolean());

            PartidaDTO dto = service.jugarCarta(J1, p.getId(), req(ultima));

            assertThat(dto.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
        }

        @Test
        @DisplayName("PS-P06 si pasar termina la partida, notifica una vez")
        void notificaAlPasar() {
            Partida p = aPuntoDeTerminar();
            enCampo(p, J1, unidad("En campo", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);

            service.pasar(J1, p.getId());

            verify(jugadorClient, times(1)).reportMatchResult(p.getId(), J1, J2, J1, false);
        }

        @Test
        @DisplayName("PS-L08 regresión DT-10: si usar-lider termina la partida, notifica una vez")
        void notificaAlUsarLider() {
            Partida p = registrar(partidaEnCurso(mazo(J1, lider(Faccion.NILFGAARD, LIDER_DOUBLE_CAC)), mazo(J2, null)));
            p.setRondaActual(2);
            p.setVidasJugadorDos(1);
            p.setJugadorDosPaso(true);
            enCampo(p, J1, unidad("En campo", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);

            service.usarLider(J1, p.getId(), null);

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            verify(jugadorClient, times(1)).reportMatchResult(p.getId(), J1, J2, J1, false);
        }

        @Test
        @DisplayName("Consultar una partida terminada con el resultado pendiente lo reintenta (DT-11)")
        void getPartidaReintenta() {
            Partida p = enJuego();
            p.setEstado(EstadoPartida.TERMINADA);
            p.setGanadorId(J2);
            p.setResultadoNotificado(false);

            service.getPartida(J1, p.getId());

            verify(jugadorClient).reportMatchResult(p.getId(), J1, J2, J2, false);
            assertThat(p.getResultadoNotificado()).isTrue();
        }

        @Test
        @DisplayName("En empate notifica ganador null y empate = true")
        void notificaEmpate() {
            Partida p = enJuego();
            p.setRondaActual(2);
            p.setVidasJugadorUno(1);
            p.setVidasJugadorDos(1);

            resolverRonda(p);

            verify(jugadorClient).reportMatchResult(p.getId(), J1, J2, null, true);
        }
    }

    // ==================== pasar ====================

    @Nested
    @DisplayName("pasar")
    class Pasar {

        private final Partida p = enJuego();

        @Test
        @DisplayName("PS-P01 si el rival no pasó: queda pasado, turno al rival, sin resolución")
        void rivalNoPaso() {
            service.pasar(J1, p.getId());

            assertThat(p.isJugadorUnoPaso()).isTrue();
            assertThat(p.getTurnoJugadorId()).isEqualTo(J2);
            assertThat(p.getRondas()).isEmpty();
        }

        @Test
        @DisplayName("PS-P02 si el rival ya pasó, se resuelve la ronda")
        void rivalPaso() {
            resolverRonda(p);

            assertThat(p.getRondas()).hasSize(1);
        }

        @Test
        @DisplayName("PS-P03 fuera de turno → 409")
        void fueraDeTurno() {
            p.setTurnoJugadorId(J2);

            assertStatus(() -> service.pasar(J1, p.getId()), CONFLICT, "It is not your turn");
        }

        @Test
        @DisplayName("PS-P04 ya pasó → 409")
        void yaPaso() {
            p.setJugadorUnoPaso(true);

            assertStatus(() -> service.pasar(J1, p.getId()), CONFLICT, "already passed");
        }

        @Test
        @DisplayName("PS-P05 partida no EN_CURSO → 409")
        void noEnCurso() {
            p.setEstado(EstadoPartida.MULLIGAN);

            assertStatus(() -> service.pasar(J1, p.getId()), CONFLICT, "not in progress");
        }
    }

    // ==================== usarLider ====================

    @Nested
    @DisplayName("usarLider")
    class UsarLider {

        private final Partida p = enJuego(LIDER_CLEAR_WEATHER, null);

        {
            relleno(p, J1);
        }

        @Test
        @DisplayName("PS-L01 delega en LiderService, marca el líder y pasa el turno")
        void caminoFeliz() {
            UsarLiderRequest r = new UsarLiderRequest();

            service.usarLider(J1, p.getId(), r);

            verify(liderService).procesarLider(p, J1, r);
            assertThat(p.isLiderUsadoJugadorUno()).isTrue();
            assertThat(p.getTurnoJugadorId()).isEqualTo(J2);
        }

        @Test
        @DisplayName("PS-L02 líder ya usado → 409 sin llamar a LiderService")
        void yaUsado() {
            p.setLiderUsadoJugadorUno(true);

            assertStatus(() -> service.usarLider(J1, p.getId(), null), CONFLICT, "already used");
            verifyNoInteractions(liderService);
        }

        @Test
        @DisplayName("PS-L03 ya pasó / fuera de turno / no EN_CURSO → 409")
        void validacionesDeTurno() {
            p.setJugadorUnoPaso(true);
            assertStatus(() -> service.usarLider(J1, p.getId(), null), CONFLICT, "already passed");

            p.setJugadorUnoPaso(false);
            p.setTurnoJugadorId(J2);
            assertStatus(() -> service.usarLider(J1, p.getId(), null), CONFLICT, "It is not your turn");

            p.setEstado(EstadoPartida.TERMINADA);
            assertStatus(() -> service.usarLider(J1, p.getId(), null), CONFLICT, "not in progress");
            verifyNoInteractions(liderService);
        }

        @Test
        @DisplayName("PS-L04 si LiderService falla, se propaga y el líder no queda marcado")
        void liderFalla() {
            doThrow(new ResponseStatusException(UNPROCESSABLE_ENTITY, "requires target"))
                    .when(liderService).procesarLider(any(), any(), any());

            assertStatus(() -> service.usarLider(J1, p.getId(), null), UNPROCESSABLE_ENTITY, "requires target");
            assertThat(p.isLiderUsadoJugadorUno()).isFalse();
        }

        @Test
        @DisplayName("PS-L05 request null llega como null a LiderService")
        void requestNull() {
            service.usarLider(J1, p.getId(), null);

            verify(liderService).procesarLider(p, J1, null);
        }

        @Test
        @DisplayName("PS-L06 si la mano queda vacía, paso automático")
        void pasoAutomatico() {
            mesa.en(J1, MANO).forEach(c -> c.setZona(CEMENTERIO));

            service.usarLider(J1, p.getId(), null);

            assertThat(p.isJugadorUnoPaso()).isTrue();
        }

        @Test
        @DisplayName("PS-L07 mano vacía y rival pasado → se resuelve la ronda")
        void resuelveRonda() {
            mesa.en(J1, MANO).forEach(c -> c.setZona(CEMENTERIO));
            p.setJugadorDosPaso(true);

            service.usarLider(J1, p.getId(), null);

            assertThat(p.getRondas()).hasSize(1);
        }

        @Test
        @DisplayName("PS-L09 rival pasado y al actor le quedan cartas → conserva el turno")
        void conservaTurno() {
            p.setJugadorDosPaso(true);

            service.usarLider(J1, p.getId(), null);

            assertThat(p.getTurnoJugadorId()).isEqualTo(J1);
        }
    }

    // ==================== getResultado (DT-13) ====================

    @Nested
    @DisplayName("getResultado (DT-13)")
    class Resultado {

        private final Partida p = enJuego();

        @Test
        @DisplayName("RS-01 devuelve jugadores, estado, ganador, empate y abandono")
        void devuelveElResultado() {
            p.setEstado(EstadoPartida.TERMINADA);
            p.setGanadorId(J2);
            p.setAbandonadaPor(J1);

            ResultadoPartidaDTO r = service.getResultado(J2, p.getId());

            assertThat(r.getPartidaId()).isEqualTo(p.getId());
            assertThat(r.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            assertThat(r.getJugadorUnoId()).isEqualTo(J1);
            assertThat(r.getJugadorDosId()).isEqualTo(J2);
            assertThat(r.getGanadorId()).isEqualTo(J2);
            assertThat(r.isEmpate()).isFalse();
            assertThat(r.getAbandonadaPor()).isEqualTo(J1);
        }

        @Test
        @DisplayName("RS-02 quien no jugó la partida recibe 404")
        void noParticipante() {
            assertStatus(() -> service.getResultado(AJENO, p.getId()), NOT_FOUND, "Match not found");
        }

        @Test
        @DisplayName("RS-03 NO reintenta la notificación pendiente (evita el bucle con jugador-service)")
        void noReintenta() {
            p.setEstado(EstadoPartida.TERMINADA);
            p.setGanadorId(J1);
            p.setResultadoNotificado(false);

            service.getResultado(J1, p.getId());

            verifyNoInteractions(jugadorClient);
            assertThat(p.getResultadoNotificado()).isFalse();
        }
    }

    // ==================== abandonar (DT-12) ====================

    @Nested
    @DisplayName("abandonar (DT-12)")
    class Abandonar {

        private final Partida p = enJuego();

        @Test
        @DisplayName("AB-01 J1 abandona en curso: TERMINADA, gana J2, se registra quién abandonó y se notifica")
        void j1Abandona() {
            PartidaDTO dto = service.abandonar(J1, p.getId());

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            assertThat(p.getGanadorId()).isEqualTo(J2);
            assertThat(p.getAbandonadaPor()).isEqualTo(J1);
            assertThat(p.isEmpate()).isFalse();
            assertThat(p.getFinishedAt()).isNotNull();
            assertThat(dto.getAbandonadaPor()).isEqualTo(J1);
            assertThat(dto.getGanadorId()).isEqualTo(J2);
            verify(jugadorClient, times(1)).reportMatchResult(p.getId(), J1, J2, J2, false);
        }

        @Test
        @DisplayName("AB-02 si abandona J2, gana J1")
        void j2Abandona() {
            service.abandonar(J2, p.getId());

            assertThat(p.getGanadorId()).isEqualTo(J1);
            assertThat(p.getAbandonadaPor()).isEqualTo(J2);
        }

        @Test
        @DisplayName("AB-03 se puede abandonar durante el mulligan")
        void enMulligan() {
            p.setEstado(EstadoPartida.MULLIGAN);

            service.abandonar(J1, p.getId());

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
        }

        @Test
        @DisplayName("AB-04 no exige turno: se puede abandonar mientras juega el rival")
        void sinTurno() {
            p.setTurnoJugadorId(J2);

            assertThatCode(() -> service.abandonar(J1, p.getId())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("AB-05 una partida ya terminada → 409 y no se notifica de nuevo")
        void yaTerminada() {
            p.setEstado(EstadoPartida.TERMINADA);

            assertStatus(() -> service.abandonar(J1, p.getId()), CONFLICT, "already finished");
            verifyNoInteractions(jugadorClient);
        }

        @Test
        @DisplayName("AB-06 un no participante → 404")
        void noParticipante() {
            assertStatus(() -> service.abandonar(AJENO, p.getId()), NOT_FOUND, "Match not found");
        }

        @Test
        @DisplayName("AB-07 después de abandonar no se puede jugar ni volver a abandonar")
        void despues() {
            CartaPartida carta = relleno(p, J1);
            service.abandonar(J1, p.getId());

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(carta)), CONFLICT, "not in progress");
            assertStatus(() -> service.abandonar(J2, p.getId()), CONFLICT, "already finished");
        }
    }

    // ==================== resolución de ronda ====================

    @Nested
    @DisplayName("Resolución de ronda")
    class Resolucion {

        private final Partida p = enJuego();

        @Test
        @DisplayName("PS-R01 J1 gana: ronda registrada, J2 pierde vida, turno a J1, ronda 2")
        void ganaJ1() {
            enCampo(p, J1, unidad("Quince", CUERPO_A_CUERPO, 15), CUERPO_A_CUERPO);
            enCampo(p, J2, unidad("Diez", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

            resolverRonda(p);

            Ronda r = ultimaRonda(p);
            assertThat(r.getNumeroRonda()).isEqualTo(1);
            assertThat(r.getPuntajeJugadorUno()).isEqualTo(15);
            assertThat(r.getPuntajeJugadorDos()).isEqualTo(10);
            assertThat(r.getGanadorId()).isEqualTo(J1);
            assertThat(p.getVidasJugadorUno()).isEqualTo(2);
            assertThat(p.getVidasJugadorDos()).isEqualTo(1);
            assertThat(p.getTurnoJugadorId()).isEqualTo(J1);
            assertThat(p.getRondaActual()).isEqualTo(2);
            verify(rondaRepo).save(r);
        }

        @Test
        @DisplayName("PS-R02 J2 gana: simétrico")
        void ganaJ2() {
            enCampo(p, J2, unidad("Quince", CUERPO_A_CUERPO, 15), CUERPO_A_CUERPO);

            resolverRonda(p);

            assertThat(ultimaRonda(p).getGanadorId()).isEqualTo(J2);
            assertThat(p.getVidasJugadorUno()).isEqualTo(1);
            assertThat(p.getTurnoJugadorId()).isEqualTo(J2);
        }

        @Test
        @DisplayName("PS-R03 empate: ronda empatada, ambos pierden una vida, turno sorteado")
        void empate() {
            enCampo(p, J1, unidad("Diez", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);
            enCampo(p, J2, unidad("Diez", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

            resolverRonda(p);

            assertThat(ultimaRonda(p).isEmpate()).isTrue();
            assertThat(ultimaRonda(p).getGanadorId()).isNull();
            assertThat(p.getVidasJugadorUno()).isEqualTo(1);
            assertThat(p.getVidasJugadorDos()).isEqualTo(1);
            assertThat(p.getTurnoJugadorId()).isIn(J1, J2);
        }

        @Test
        @DisplayName("PS-R04 todo lo que está en CAMPO va al cementerio sin fila; mano y mazo intactos")
        void limpiaElCampo() {
            List<CartaPartida> campo = List.of(
                    enCampo(p, J1, unidad("U", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO),
                    enCampo(p, J2, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO),
                    enCampo(p, J1, especial("Señuelo", DECOY), DISTANCIA));
            CartaPartida cuerno = enCampo(p, J2, especial("Cuerno", CUERNO_DEL_COMANDANTE), ASEDIO);
            cuerno.setEsSlotLateral(true);
            CartaPartida mano = relleno(p, J1);
            CartaPartida mazoJ2 = mesa.llenarMazo(p, J2, unidad("Z", ASEDIO, 1), 3).get(0);

            p.setRondaActual(3);       // ronda 3: no se roba, para no mover mano y mazo
            p.setVidasJugadorUno(2);
            p.setVidasJugadorDos(2);
            resolverRonda(p);

            assertThat(campo).allSatisfy(c -> {
                assertThat(c.getZona()).isEqualTo(CEMENTERIO);
                assertThat(c.getFilaEnCampo()).isNull();
            });
            assertThat(cuerno.getZona()).isEqualTo(CEMENTERIO);
            assertThat(mano.getZona()).isEqualTo(MANO);
            assertThat(mazoJ2.getZona()).isEqualTo(MAZO);
        }

        @Test
        @DisplayName("PS-R05 se reinician los flags de pase")
        void reiniciaPases() {
            resolverRonda(p);

            assertThat(p.isJugadorUnoPaso()).isFalse();
            assertThat(p.isJugadorDosPaso()).isFalse();
        }

        @Test
        @DisplayName("PS-R06 tras la ronda 1 cada jugador roba 2")
        void robaDosTrasRonda1() {
            mesa.llenarMazo(p, J1, unidad("Z1", ASEDIO, 1), 3);
            mesa.llenarMazo(p, J2, unidad("Z2", ASEDIO, 1), 3);
            enCampo(p, J1, unidad("Gana", ASEDIO, 5), ASEDIO);

            resolverRonda(p);

            assertThat(mesa.en(J1, MANO)).hasSize(2);
            assertThat(mesa.en(J2, MANO)).hasSize(2);
        }

        @Test
        @DisplayName("PS-R07 tras la ronda 2 cada jugador roba 1")
        void robaUnaTrasRonda2() {
            p.setRondaActual(2);
            mesa.llenarMazo(p, J1, unidad("Z1", ASEDIO, 1), 3);
            mesa.llenarMazo(p, J2, unidad("Z2", ASEDIO, 1), 3);
            enCampo(p, J1, unidad("Gana", ASEDIO, 5), ASEDIO);

            resolverRonda(p);

            assertThat(mesa.en(J1, MANO)).hasSize(1);
            assertThat(mesa.en(J2, MANO)).hasSize(1);
            assertThat(p.getRondaActual()).isEqualTo(3);
        }

        @Test
        @DisplayName("PS-R08 con 1 carta en el mazo roba 1 sin error")
        void mazoCorto() {
            mesa.llenarMazo(p, J1, unidad("Z1", ASEDIO, 1), 1);

            resolverRonda(p);

            assertThat(mesa.en(J1, MANO)).hasSize(1);
            assertThat(mesa.en(J1, MAZO)).isEmpty();
        }

        @Test
        @DisplayName("PS-R09 el puntaje aplica cuerno y líder pasivo usado (5 × 2 × 2 = 20)")
        void modificadores() {
            Partida conLider = enJuego(LIDER_DOUBLE_CAC, null);
            conLider.setLiderUsadoJugadorUno(true);
            enCampo(conLider, J1, unidad("Cinco", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);
            CartaPartida cuerno = enCampo(conLider, J1, especial("Cuerno", CUERNO_DEL_COMANDANTE), CUERPO_A_CUERPO);
            cuerno.setEsSlotLateral(true);

            resolverRonda(conLider);

            assertThat(ultimaRonda(conLider).getPuntajeJugadorUno()).isEqualTo(20);
        }

        @Test
        @DisplayName("PS-R10 LIDER_DOUBLE_SPIES usado por J1 dobla los espías de ambos campos")
        void dobleEspiasAmbosCampos() {
            Partida conLider = enJuego(LIDER_DOUBLE_SPIES, null);
            conLider.setLiderUsadoJugadorUno(true);
            enCampo(conLider, J1, conHabilidad(unidad("Espía 4", ASEDIO, 4), ESPIA), ASEDIO);
            enCampo(conLider, J2, conHabilidad(unidad("Espía 3", ASEDIO, 3), ESPIA), ASEDIO);

            resolverRonda(conLider);

            assertThat(ultimaRonda(conLider).getPuntajeJugadorUno()).isEqualTo(8);
            assertThat(ultimaRonda(conLider).getPuntajeJugadorDos()).isEqualTo(6);
        }

        @Test
        @DisplayName("PS-R11 un clima en el campo de J1 también afecta a J2")
        void climaAfectaAAmbos() {
            enCampo(p, J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO);
            enCampo(p, J2, unidad("Diez", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);

            resolverRonda(p);

            assertThat(ultimaRonda(p).getPuntajeJugadorDos()).isEqualTo(1);
        }

        @Test
        @DisplayName("PS-R12 un espía de J2 en el campo de J1 suma para J1")
        void espiaSumaAlDuenoActual() {
            enCampo(p, J1, conHabilidad(unidad("Espía", ASEDIO, 4), ESPIA), ASEDIO);

            resolverRonda(p);

            assertThat(ultimaRonda(p).getPuntajeJugadorUno()).isEqualTo(4);
            assertThat(ultimaRonda(p).getPuntajeJugadorDos()).isZero();
        }
    }

    // ==================== fin de partida ====================

    @Nested
    @DisplayName("Fin de partida")
    class Fin {

        private final Partida p = enJuego();

        private void estado(int ronda, int vidasJ1, int vidasJ2) {
            p.setRondaActual(ronda);
            p.setVidasJugadorUno(vidasJ1);
            p.setVidasJugadorDos(vidasJ2);
        }

        private void ganaJ1() {
            enCampo(p, J1, unidad("Gana", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);
        }

        private void ganaJ2() {
            enCampo(p, J2, unidad("Gana", CUERPO_A_CUERPO, 10), CUERPO_A_CUERPO);
        }

        @Test
        @DisplayName("PS-F01 J1 gana 2-0: TERMINADA, ganador J1, finishedAt, sin robo ni ronda nueva")
        void ganaJ1DosCero() {
            estado(2, 2, 1);
            mesa.llenarMazo(p, J1, unidad("Z", ASEDIO, 1), 3);
            ganaJ1();

            resolverRonda(p);

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            assertThat(p.getGanadorId()).isEqualTo(J1);
            assertThat(p.isEmpate()).isFalse();
            assertThat(p.getFinishedAt()).isNotNull();
            assertThat(p.getRondaActual()).isEqualTo(2);
            assertThat(mesa.en(J1, MANO)).isEmpty();
        }

        @Test
        @DisplayName("PS-F02 J2 gana 2-0")
        void ganaJ2DosCero() {
            estado(2, 1, 2);
            ganaJ2();

            resolverRonda(p);

            assertThat(p.getGanadorId()).isEqualTo(J2);
        }

        @Test
        @DisplayName("PS-F03 1-1 y J1 gana la tercera")
        void ganaJ1EnLaTercera() {
            estado(3, 1, 1);
            ganaJ1();

            resolverRonda(p);

            assertThat(p.getGanadorId()).isEqualTo(J1);
        }

        @Test
        @DisplayName("PS-F04 empate en R1 y J1 gana R2 → gana J1")
        void empateYGana() {
            estado(2, 1, 1);
            ganaJ1();

            resolverRonda(p);

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            assertThat(p.getGanadorId()).isEqualTo(J1);
        }

        @Test
        @DisplayName("PS-F05 dos empates → empate de partida, sin ganador")
        void dobleEmpate() {
            estado(2, 1, 1);

            resolverRonda(p);

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            assertThat(p.isEmpate()).isTrue();
            assertThat(p.getGanadorId()).isNull();
        }

        @Test
        @DisplayName("PS-F06 1-1 y empate en la tercera → empate")
        void empateEnLaTercera() {
            estado(3, 1, 1);

            resolverRonda(p);

            assertThat(p.isEmpate()).isTrue();
        }

        @Test
        @DisplayName("PS-F07 rama 'ronda 3 con vidas > 0': gana quien tenga más vidas (inalcanzable con 2 vidas)")
        void ramaTerceraRonda() {
            estado(3, 2, 2);
            ganaJ1();

            resolverRonda(p);

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            assertThat(p.getVidasJugadorDos()).isEqualTo(1);
            assertThat(p.getGanadorId()).isEqualTo(J1);
        }

        @Test
        @DisplayName("PS-F07b misma rama con empate de ronda → empate de partida")
        void ramaTerceraRondaEmpate() {
            estado(3, 2, 2);

            resolverRonda(p);

            assertThat(p.getEstado()).isEqualTo(EstadoPartida.TERMINADA);
            assertThat(p.isEmpate()).isTrue();
        }

        @Test
        @DisplayName("PS-F08 terminada: jugar, pasar, usar líder y mulligan → 409; consultar → OK")
        void terminada() {
            p.setEstado(EstadoPartida.TERMINADA);
            CartaPartida carta = relleno(p, J1);

            assertStatus(() -> service.jugarCarta(J1, p.getId(), req(carta)), CONFLICT, "not in progress");
            assertStatus(() -> service.pasar(J1, p.getId()), CONFLICT, "not in progress");
            assertStatus(() -> service.usarLider(J1, p.getId(), null), CONFLICT, "");
            assertStatus(() -> service.mulligan(J1, p.getId(), new MulliganRequest()), CONFLICT, "");
            assertThatCode(() -> service.getPartida(J1, p.getId())).doesNotThrowAnyException();
        }
    }

    // ==================== DTO ====================

    @Nested
    @DisplayName("Armado del DTO")
    class Dto {

        private final Partida p = enJuego();

        @Test
        @DisplayName("PS-D01 desde J2: yo = J2 y los puntajes de las rondas se invierten")
        void perspectivaJ2() {
            Ronda r = new Ronda();
            r.setNumeroRonda(1);
            r.setPuntajeJugadorUno(15);
            r.setPuntajeJugadorDos(9);
            r.setGanadorId(J1);
            p.getRondas().add(r);

            PartidaDTO dto = service.getPartida(J2, p.getId());

            assertThat(dto.getYo().getJugadorId()).isEqualTo(J2);
            assertThat(dto.getOponente().getJugadorId()).isEqualTo(J1);
            assertThat(dto.getRondas().get(0).getMiPuntaje()).isEqualTo(9);
            assertThat(dto.getRondas().get(0).getPuntajeOponente()).isEqualTo(15);
        }

        @Test
        @DisplayName("PS-D02 la mano rival se oculta; el cementerio rival se ve")
        void ocultacion() {
            relleno(p, J2);
            relleno(p, J2);
            mesa.poner(p, J2, unidad("Caído", ASEDIO, 3), CEMENTERIO, null);

            PartidaDTO dto = service.getPartida(J1, p.getId());

            assertThat(dto.getOponente().getMano()).isNull();
            assertThat(dto.getOponente().getManoCount()).isEqualTo(2);
            assertThat(dto.getOponente().getCementerio()).hasSize(1);
        }

        @Test
        @DisplayName("PS-D03/D05 cartas reveladas: solo las que siguen en la mano rival; tolera espacios y coma final")
        void cartasReveladas() {
            CartaPartida a = relleno(p, J2);
            CartaPartida b = relleno(p, J2);
            CartaPartida jugada = enCampo(p, J2, unidad("Ya jugada", ASEDIO, 1), ASEDIO);
            p.setCartasReveladasJ1(a.getId() + ", " + b.getId() + "," + jugada.getId() + ",");

            PartidaDTO dto = service.getPartida(J1, p.getId());

            assertThat(dto.getOponente().getCartasReveladas())
                    .extracting(CartaPartidaDTO::getId).containsExactlyInAnyOrder(a.getId(), b.getId());
            assertThat(dto.getYo().getCartasReveladas()).isNull();
        }

        @Test
        @DisplayName("PS-D04 sin cartas reveladas → null en ambos lados")
        void sinReveladas() {
            relleno(p, J2);

            PartidaDTO dto = service.getPartida(J1, p.getId());

            assertThat(dto.getOponente().getCartasReveladas()).isNull();
            assertThat(dto.getYo().getCartasReveladas()).isNull();
        }

        @Test
        @DisplayName("PS-D06 el slot lateral aparece en su campo y no en la lista de la fila")
        void slotLateral() {
            CartaPartida cuerno = enCampo(p, J1, especial("Cuerno", CUERNO_DEL_COMANDANTE), DISTANCIA);
            cuerno.setEsSlotLateral(true);
            enCampo(p, J1, unidad("Arquero", DISTANCIA, 4), DISTANCIA);

            TableroDTO t = service.getPartida(J1, p.getId()).getYo().getTablero();

            assertThat(t.getSlotLateralDistancia().getId()).isEqualTo(cuerno.getId());
            assertThat(t.getDistancia()).extracting(CartaPartidaDTO::getId).doesNotContain(cuerno.getId());
            assertThat(t.getFuerzaDistancia()).isEqualTo(8);
        }

        @Test
        @DisplayName("PS-D07 climaEnCampo incluye los climas de ambos campos")
        void climaEnCampo() {
            enCampo(p, J1, clima("Escarcha", CUERPO_A_CUERPO), CUERPO_A_CUERPO);
            enCampo(p, J2, clima("Niebla", ASEDIO), ASEDIO);

            assertThat(service.getPartida(J1, p.getId()).getClimaEnCampo()).hasSize(2);
        }

        // Regresión DT-19: antes fallaba (ver docs/deuda-tecnica.md#dt-19).
        @Test
        @DisplayName("PS-D08 con LIDER_DOUBLE_SPIES activo, la fuerza del tablero coincide con la de la resolución")
        void dobleEspiasEnElTablero() {
            Partida conLider = enJuego(LIDER_DOUBLE_SPIES, null);
            conLider.setLiderUsadoJugadorUno(true);
            enCampo(conLider, J1, conHabilidad(unidad("Espía", ASEDIO, 4), ESPIA), ASEDIO);

            assertThat(service.getPartida(J1, conLider.getId()).getYo().getFuerzaTotal()).isEqualTo(8);
        }

        @Test
        @DisplayName("PS-D09 sin líder → lider null, sin NPE")
        void sinLider() {
            assertThat(service.getPartida(J1, p.getId()).getYo().getLider()).isNull();
        }

        @Test
        @DisplayName("PS-D10 esMiTurno es true solo para quien tiene el turno")
        void esMiTurno() {
            assertThat(service.getPartida(J1, p.getId()).isEsMiTurno()).isTrue();
            assertThat(service.getPartida(J2, p.getId()).isEsMiTurno()).isFalse();
        }
    }

    // ==================== DT-15 ====================

    // Regresión DT-15: antes el líder se leía de partida.getMazoJugadorX().getLider() en cada resolución.
    @Test
    @DisplayName("PS-X01 cambiar el líder del mazo en plena partida no afecta la resolución (DT-15)")
    void liderLeidoEnVivo() {
        Partida p = enJuego(LIDER_DOUBLE_CAC, null);
        p.setLiderUsadoJugadorUno(true);
        enCampo(p, J1, unidad("Cinco", CUERPO_A_CUERPO, 5), CUERPO_A_CUERPO);

        p.getMazoJugadorUno().setLider(lider(Faccion.NILFGAARD, LIDER_CLEAR_WEATHER));
        resolverRonda(p);

        assertThat(ultimaRonda(p).getPuntajeJugadorUno()).isEqualTo(10);
    }

    @Test
    @DisplayName("PS-X02 cambiar el líder del mazo en plena partida no cambia el líder que muestra el DTO")
    void dtoMuestraElLiderOriginal() {
        Partida p = enJuego(LIDER_DOUBLE_CAC, null);
        CartaCatalogo original = p.getMazoJugadorUno().getLider();

        p.getMazoJugadorUno().setLider(lider(Faccion.NILFGAARD, LIDER_CLEAR_WEATHER));

        assertThat(service.getPartida(J1, p.getId()).getYo().getLider().getId()).isEqualTo(original.getId());
    }

    @Test
    @DisplayName("PS-X03 agregar un líder al mazo de quien empezó sin líder no le da uno en la partida")
    void sinLiderNoGanaUno() {
        Partida p = enJuego(null, null);
        relleno(p, J1);

        p.getMazoJugadorUno().setLider(lider(Faccion.NILFGAARD, LIDER_DOUBLE_CAC));

        assertThat(service.getPartida(J1, p.getId()).getYo().getLider()).isNull();
        verifyNoInteractions(liderService);
    }
}
