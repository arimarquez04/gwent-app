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
     * Colección inicial (DT-17): si el jugador todavía no tiene ninguna carta, le otorga todas las cartas neutrales
     * (no líderes) con sus copias máximas y un líder por facción (el de id más bajo). Como la colección solo crece,
     * "vacía" equivale a "nunca la recibió". Se llama antes de cualquier operación sobre la colección o los mazos.
     */
    @Transactional
    public void asegurarColeccionInicial(UUID jugadorId) {
        if (cartaJugadorRepo.existsByJugadorId(jugadorId)) return;

        List<CartaCatalogo> catalogo = cartaCatalogoRepo.findAll().stream()
                .filter(c -> c.getDeletedAt() == null)
                .toList();
        List<CartaJugador> inicial = new ArrayList<>();
        catalogo.stream()
                .filter(c -> c.getFaccion() == Faccion.NEUTRAL && c.getTipo() != TipoCarta.LIDER)
                .forEach(c -> inicial.add(nueva(jugadorId, c, Math.max(1, c.getMaxCopias()))));
        catalogo.stream()
                .filter(c -> c.getTipo() == TipoCarta.LIDER)
                .collect(Collectors.groupingBy(CartaCatalogo::getFaccion,
                        Collectors.minBy(Comparator.comparing(CartaCatalogo::getId))))
                .values()
                .forEach(lider -> lider.ifPresent(l -> inicial.add(nueva(jugadorId, l, 1))));

        cartaJugadorRepo.saveAll(inicial);
        log.info("Colección inicial otorgada a {}: {} carta(s)", jugadorId, inicial.size());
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
