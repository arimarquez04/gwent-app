package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.domain.enums.Faccion;
import com.arimar.gwent.ingameservice.domain.enums.TipoCarta;
import com.arimar.gwent.ingameservice.dto.CartaJugadorDTO;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.CartaJugador;
import com.arimar.gwent.ingameservice.repository.CartaCatalogoRepository;
import com.arimar.gwent.ingameservice.repository.CartaJugadorRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CartaJugadorService {

    private final CartaJugadorRepository cartaJugadorRepo;
    private final CartaCatalogoRepository cartaCatalogoRepo;

    /**
     * Colección inicial (DT-17). Alcanza para armar un mazo de cualquier facción (22 unidades o más con las neutrales):
     * <ul>
     *   <li>todas las cartas neutrales que no son líderes, con sus copias máximas;</li>
     *   <li>todas las unidades <b>no héroe</b> de cada facción, con sus copias máximas;</li>
     *   <li>un líder por facción (el de id más bajo).</li>
     * </ul>
     * Quedan para desbloquear los héroes, los demás líderes y las especiales y climas de facción.
     *
     * <p>Completa en vez de otorgar una sola vez: agrega lo que falte y sube a la cantidad inicial lo que tenga menos
     * copias, así también los jugadores que recibieron una colección inicial más chica quedan al día. Nunca quita nada:
     * la colección solo crece. Si ya está completa no guarda nada. Se llama antes de cualquier operación sobre la
     * colección o los mazos.
     */
    @Transactional
    public void asegurarColeccionInicial(UUID jugadorId) {
        Map<Long, CartaJugador> propias = cartaJugadorRepo.findByJugadorId(jugadorId).stream()
                .collect(Collectors.toMap(cj -> cj.getCartaCatalogo().getId(), cj -> cj, (a, b) -> a));

        List<CartaJugador> cambios = new ArrayList<>();
        coleccionInicial().forEach((carta, cantidad) -> {
            CartaJugador cj = propias.get(carta.getId());
            if (cj == null) {
                cambios.add(nueva(jugadorId, carta, cantidad));
            } else if (cj.getCantidad() < cantidad) {
                cj.setCantidad(cantidad);
                cambios.add(cj);
            }
        });
        if (cambios.isEmpty()) return;

        cartaJugadorRepo.saveAll(cambios);
        log.info("Colección inicial completada para {}: {} carta(s) agregadas o con más copias", jugadorId, cambios.size());
    }

    /** Cada carta de la colección inicial con la cantidad de copias que se otorga. */
    private Map<CartaCatalogo, Integer> coleccionInicial() {
        List<CartaCatalogo> catalogo = cartaCatalogoRepo.findAll().stream()
                .filter(c -> c.getDeletedAt() == null)
                .toList();
        Map<CartaCatalogo, Integer> inicial = new java.util.LinkedHashMap<>();
        catalogo.stream()
                .filter(c -> (c.getFaccion() == Faccion.NEUTRAL && c.getTipo() != TipoCarta.LIDER)
                        || (c.getTipo() == TipoCarta.UNIDAD && !c.isEsHeroe()))
                .forEach(c -> inicial.put(c, Math.max(1, c.getMaxCopias())));
        catalogo.stream()
                .filter(c -> c.getTipo() == TipoCarta.LIDER)
                .collect(Collectors.groupingBy(CartaCatalogo::getFaccion,
                        Collectors.minBy(Comparator.comparing(CartaCatalogo::getId))))
                .values()
                .forEach(lider -> lider.ifPresent(l -> inicial.put(l, 1)));
        return inicial;
    }

    private static CartaJugador nueva(UUID jugadorId, CartaCatalogo carta, int cantidad) {
        CartaJugador cj = new CartaJugador();
        cj.setJugadorId(jugadorId);
        cj.setCartaCatalogo(carta);
        cj.setCantidad(cantidad);
        return cj;
    }

    public List<CartaJugadorDTO> unlockCards(UUID jugadorId, List<Long> cardIds) {
        asegurarColeccionInicial(jugadorId);
        List<CartaCatalogo> cartas = cartaCatalogoRepo.findAllById(cardIds);
        if (cartas.size() != cardIds.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "One or more cards not found in catalog");
        }

        Map<Long, CartaJugador> existingMap = cartaJugadorRepo
                .findByJugadorIdAndCartaCatalogoIdIn(jugadorId, cardIds)
                .stream()
                .collect(Collectors.toMap(cj -> cj.getCartaCatalogo().getId(), cj -> cj));

        List<CartaJugador> toSave = new ArrayList<>();
        for (CartaCatalogo carta : cartas) {
            CartaJugador existing = existingMap.get(carta.getId());
            if (existing == null) {
                CartaJugador cj = new CartaJugador();
                cj.setJugadorId(jugadorId);
                cj.setCartaCatalogo(carta);
                cj.setCantidad(1);
                toSave.add(cj);
            } else if (existing.getCantidad() < carta.getMaxCopias()) {
                existing.setCantidad(existing.getCantidad() + 1);
                toSave.add(existing);
            }
            // cantidad == maxCopias → skip silenciosamente
        }

        return cartaJugadorRepo.saveAll(toSave).stream()
                .map(CartaJugadorDTO::from)
                .toList();
    }

    public List<CartaJugadorDTO> getMyCards(UUID jugadorId) {
        asegurarColeccionInicial(jugadorId);
        return cartaJugadorRepo.findByJugadorId(jugadorId).stream()
                .map(CartaJugadorDTO::from)
                .toList();
    }
}
