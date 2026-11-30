package com.arimar.gwent.ingameservice.support;

import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.domain.enums.ZonaCarta;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.CartaPartida;
import com.arimar.gwent.ingameservice.entity.Partida;
import com.arimar.gwent.ingameservice.repository.CartaPartidaRepository;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link CartaPartidaRepository} de Mockito respaldado por una lista en memoria.
 *
 * <p>Se comporta como un {@code EntityManager}: las consultas devuelven las <b>mismas instancias</b>
 * que el servicio modificó, así que un cambio de zona se ve en la consulta siguiente.
 * Las listas devueltas son {@link ArrayList} mutables porque el código de producción hace
 * {@code remove/add} sobre ellas (por ejemplo, en el mulligan).
 *
 * <p>Sigue siendo un mock: se puede usar {@code verify(mesa.repo).saveAll(...)}.
 */
public final class MesaEnMemoria {

    private final List<CartaPartida> cartas = new ArrayList<>();
    public final CartaPartidaRepository repo = mock(CartaPartidaRepository.class);

    public MesaEnMemoria() {
        when(repo.findByPartidaAndJugadorIdAndZona(any(), any(), any())).thenAnswer(inv -> {
            Partida partida = inv.getArgument(0);
            UUID jugadorId = inv.getArgument(1);
            ZonaCarta zona = inv.getArgument(2);
            return buscar(c -> mismaPartida(c, partida)
                    && c.getJugadorId().equals(jugadorId)
                    && c.getZona() == zona);
        });
        when(repo.findByPartidaAndJugadorId(any(), any())).thenAnswer(inv -> {
            Partida partida = inv.getArgument(0);
            UUID jugadorId = inv.getArgument(1);
            return buscar(c -> mismaPartida(c, partida) && c.getJugadorId().equals(jugadorId));
        });
        when(repo.findById(any())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return cartas.stream().filter(c -> Objects.equals(c.getId(), id)).findFirst();
        });
        when(repo.save(any())).thenAnswer(inv -> registrar(inv.getArgument(0)));
        when(repo.saveAll(any())).thenAnswer(inv -> {
            Iterable<CartaPartida> lote = inv.getArgument(0);
            List<CartaPartida> guardadas = new ArrayList<>();
            lote.forEach(c -> guardadas.add(registrar(c)));
            return guardadas;
        });
    }

    /** Crea una carta en la mesa y en {@code partida.getCartas()}. */
    public CartaPartida poner(Partida partida, UUID jugadorId, CartaCatalogo catalogo,
                              ZonaCarta zona, FilaCarta fila) {
        return registrar(PartidaFixtures.carta(partida, jugadorId, catalogo, zona, fila));
    }

    /** Pone {@code cantidad} copias de la misma carta en el MAZO del jugador. */
    public List<CartaPartida> llenarMazo(Partida partida, UUID jugadorId, CartaCatalogo catalogo, int cantidad) {
        List<CartaPartida> puestas = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) {
            puestas.add(poner(partida, jugadorId, catalogo, ZonaCarta.MAZO, null));
        }
        return puestas;
    }

    /** Cartas de un jugador en una zona (consulta directa, sin pasar por el mock). */
    public List<CartaPartida> en(UUID jugadorId, ZonaCarta zona) {
        return buscar(c -> c.getJugadorId().equals(jugadorId) && c.getZona() == zona);
    }

    /** Igual que {@link #en(UUID, ZonaCarta)} pero solo de una partida (cuando el test tiene varias). */
    public List<CartaPartida> en(Partida partida, UUID jugadorId, ZonaCarta zona) {
        return buscar(c -> mismaPartida(c, partida) && c.getJugadorId().equals(jugadorId) && c.getZona() == zona);
    }

    public List<CartaPartida> todas() {
        return Collections.unmodifiableList(cartas);
    }

    // ------------------------------------------------------------------

    private CartaPartida registrar(CartaPartida carta) {
        if (carta.getId() == null) {
            carta.setId(PartidaFixtures.siguienteIdCarta());
        }
        boolean yaEsta = cartas.stream().anyMatch(c -> c == carta);
        if (!yaEsta) {
            cartas.add(carta);
        }
        return carta;
    }

    private List<CartaPartida> buscar(Predicate<CartaPartida> filtro) {
        return cartas.stream().filter(filtro).collect(Collectors.toCollection(ArrayList::new));
    }

    private static boolean mismaPartida(CartaPartida c, Partida partida) {
        return c.getPartida() != null && Objects.equals(c.getPartida().getId(), partida.getId());
    }
}
