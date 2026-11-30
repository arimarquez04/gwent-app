package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.config.MazoReglasConfig;
import com.arimar.gwent.ingameservice.domain.enums.EstadoMazo;
import com.arimar.gwent.ingameservice.domain.enums.Faccion;
import com.arimar.gwent.ingameservice.domain.enums.TipoCarta;
import com.arimar.gwent.ingameservice.dto.*;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.CartaJugador;
import com.arimar.gwent.ingameservice.entity.Mazo;
import com.arimar.gwent.ingameservice.entity.MazoCarta;
import com.arimar.gwent.ingameservice.repository.CartaCatalogoRepository;
import com.arimar.gwent.ingameservice.repository.CartaJugadorRepository;
import com.arimar.gwent.ingameservice.repository.MazoRepository;
import com.arimar.gwent.ingameservice.repository.PartidaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MazoService {

    private static final int MAX_MAZOS_POR_FACCION = 3;

    private final MazoRepository mazoRepo;
    private final CartaCatalogoRepository catalogoRepo;
    private final CartaJugadorRepository cartaJugadorRepo;
    private final PartidaRepository partidaRepo;
    private final CartaJugadorService cartaJugadorService;
    private final MazoReglasConfig reglas;

    @Transactional
    public MazoDTO createMazo(UUID jugadorId, CreateMazoRequest req) {
        cartaJugadorService.asegurarColeccionInicial(jugadorId); // DT-17: antes de validar cartas desbloqueadas
        if (mazoRepo.countByJugadorIdAndFaccionAndDeletedAtIsNull(jugadorId, req.getFaccion()) >= MAX_MAZOS_POR_FACCION) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Deck limit reached for faction " + req.getFaccion());
        }

        Mazo mazo = new Mazo();
        mazo.setJugadorId(jugadorId);
        mazo.setFaccion(req.getFaccion());
        mazo.setNombre(req.getNombre());
        mazo.setEstado(EstadoMazo.INACTIVO);

        if (req.getLiderId() != null) {
            CartaCatalogo lider = validateLider(jugadorId, req.getFaccion(), req.getLiderId());
            mazo.setLider(lider);
        }

        if (!req.getCardEntries().isEmpty()) {
            validateCartas(jugadorId, req.getFaccion(), req.getCardEntries());
            addCartasToMazo(mazo, req.getCardEntries());
        }

        return MazoDTO.from(mazoRepo.save(mazo));
    }

    public List<MazoDTO> getMazos(UUID jugadorId) {
        return mazoRepo.findByJugadorIdAndDeletedAtIsNull(jugadorId).stream()
                .map(MazoDTO::from)
                .toList();
    }

    public MazoDTO getMazoById(UUID jugadorId, Long mazoId) {
        return MazoDTO.from(findOwnedMazo(jugadorId, mazoId));
    }

    @Transactional
    public MazoDTO updateMazo(UUID jugadorId, Long mazoId, UpdateMazoRequest req) {
        cartaJugadorService.asegurarColeccionInicial(jugadorId);
        Mazo mazo = findOwnedMazo(jugadorId, mazoId);

        if (req.getNombre() != null) {
            mazo.setNombre(req.getNombre());
        }

        if (req.getLiderId() != null) {
            if (req.getLiderId() == -1L) {
                mazo.setLider(null);
            } else {
                CartaCatalogo lider = validateLider(jugadorId, mazo.getFaccion(), req.getLiderId());
                mazo.setLider(lider);
            }
        }

        if (req.getCardEntries() != null) {
            validateCartas(jugadorId, mazo.getFaccion(), req.getCardEntries());
            mazo.getCartas().clear();
            addCartasToMazo(mazo, req.getCardEntries());

            // Un mazo activo que queda por debajo del mínimo pasa a INACTIVO en vez de rechazar la edición:
            // no hay endpoint para desactivar, así que rechazarla dejaría al jugador trabado (DT-14).
            int unidades = contarUnidades(mazo);
            if (mazo.getEstado() == EstadoMazo.ACTIVO && unidades < reglas.getMinUnidades()) {
                mazo.setEstado(EstadoMazo.INACTIVO);
                log.info("[M-{}] Mazo desactivado al editarlo: {} unidades (mínimo {})",
                        mazoId, unidades, reglas.getMinUnidades());
            }
        }

        return MazoDTO.from(mazoRepo.save(mazo));
    }

    @Transactional
    public MazoDTO setActiveMazo(UUID jugadorId, Long mazoId) {
        Mazo mazo = findOwnedMazo(jugadorId, mazoId);

        // Se revalida contra la colección actual: puede haber mazos guardados antes de validar copias (DT-14)
        problemaParaJugar(mazo).ifPresent(problema -> {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Deck cannot be activated: " + problema);
        });

        mazoRepo.findByJugadorIdAndEstadoAndFaccionAndDeletedAtIsNull(jugadorId, EstadoMazo.ACTIVO, mazo.getFaccion())
                .ifPresent(active -> {
                    active.setEstado(EstadoMazo.INACTIVO);
                    mazoRepo.save(active);
                });

        mazo.setEstado(EstadoMazo.ACTIVO);
        return MazoDTO.from(mazoRepo.save(mazo));
    }

    @Transactional
    public void deleteMazo(UUID jugadorId, Long mazoId) {
        Mazo mazo = findOwnedMazo(jugadorId, mazoId);
        // Un mazo usado en alguna partida no se puede borrar (FK de gw_partida): se archiva (DT-16)
        if (partidaRepo.existsByMazoJugadorUnoIdOrMazoJugadorDosId(mazoId, mazoId)) {
            mazo.setDeletedAt(LocalDateTime.now());
            mazo.setEstado(EstadoMazo.INACTIVO);
            mazoRepo.save(mazo);
            log.info("[M-{}] Mazo archivado (usado en partidas) por {}", mazoId, jugadorId);
        } else {
            mazoRepo.delete(mazo);
            log.info("[M-{}] Mazo borrado por {}", mazoId, jugadorId);
        }
    }

    /**
     * Motivo por el que el mazo no se puede jugar, o vacío si está en regla: menos unidades que el mínimo, o más
     * copias de una carta que las que su dueño tiene hoy en la colección. Lo usan setActiveMazo y
     * PartidaService.createPartida, para que un mazo guardado antes de validar copias no llegue a una partida (DT-14).
     */
    public Optional<String> problemaParaJugar(Mazo mazo) {
        int unidades = contarUnidades(mazo);
        if (unidades < reglas.getMinUnidades()) {
            return Optional.of("needs at least " + reglas.getMinUnidades() + " unit cards (has " + unidades + ")");
        }
        List<Long> ids = mazo.getCartas().stream().map(mc -> mc.getCartaCatalogo().getId()).toList();
        Map<Long, Integer> poseidas = copiasPoseidas(mazo.getJugadorId(), ids);
        for (MazoCarta mc : mazo.getCartas()) {
            int tiene = poseidas.getOrDefault(mc.getCartaCatalogo().getId(), 0);
            if (mc.getCantidad() > tiene) {
                return Optional.of("card '" + mc.getCartaCatalogo().getNombre() + "' has " + mc.getCantidad()
                        + " copies in the deck but you own " + tiene);
            }
        }
        return Optional.empty();
    }

    // --- private helpers ---

    private static int contarUnidades(Mazo mazo) {
        return mazo.getCartas().stream()
                .filter(mc -> mc.getCartaCatalogo().getTipo() == TipoCarta.UNIDAD)
                .mapToInt(MazoCarta::getCantidad)
                .sum();
    }

    private Map<Long, Integer> copiasPoseidas(UUID jugadorId, List<Long> cartaIds) {
        return cartaJugadorRepo.findByJugadorIdAndCartaCatalogoIdIn(jugadorId, cartaIds).stream()
                .collect(Collectors.toMap(cj -> cj.getCartaCatalogo().getId(), CartaJugador::getCantidad));
    }

    private Mazo findOwnedMazo(UUID jugadorId, Long mazoId) {
        Mazo mazo = mazoRepo.findById(mazoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Deck not found"));
        if (!mazo.getJugadorId().equals(jugadorId) || mazo.isArchivado()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Deck not found");
        }
        return mazo;
    }

    private void validateCartas(UUID jugadorId, Faccion faccionMazo, List<MazoCartaEntrada> entries) {
        // Forma de cada entrada (DT-14): id presente, sin repetir, cantidad positiva
        java.util.Set<Long> vistos = new java.util.HashSet<>();
        for (MazoCartaEntrada entry : entries) {
            if (entry.getCartaCatalogoId() == null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "cartaCatalogoId is required");
            }
            if (!vistos.add(entry.getCartaCatalogoId())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Card " + entry.getCartaCatalogoId() + " appears more than once; use cantidad instead");
            }
            if (entry.getCantidad() < 1) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Quantity for card " + entry.getCartaCatalogoId() + " must be at least 1");
            }
        }

        List<Long> ids = entries.stream().map(MazoCartaEntrada::getCartaCatalogoId).toList();
        List<CartaCatalogo> cartas = catalogoRepo.findAllById(ids);

        if (cartas.size() != ids.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "One or more cards not found in catalog");
        }

        Map<Long, CartaCatalogo> cartaMap = cartas.stream()
                .collect(Collectors.toMap(CartaCatalogo::getId, c -> c));

        for (CartaCatalogo carta : cartas) {
            if (carta.getTipo() == TipoCarta.LIDER) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Leaders must be set in the lider field, not as cards: " + carta.getNombre());
            }
            if (carta.getFaccion() != faccionMazo && carta.getFaccion() != Faccion.NEUTRAL) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Card '" + carta.getNombre() + "' does not belong to faction " + faccionMazo);
            }
        }

        Map<Long, CartaJugador> unlockedMap = cartaJugadorRepo
                .findByJugadorIdAndCartaCatalogoIdIn(jugadorId, ids)
                .stream()
                .collect(Collectors.toMap(cj -> cj.getCartaCatalogo().getId(), cj -> cj));

        for (MazoCartaEntrada entry : entries) {
            String nombre = cartaMap.get(entry.getCartaCatalogoId()).getNombre();
            CartaJugador poseida = unlockedMap.get(entry.getCartaCatalogoId());
            if (poseida == null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Card '" + nombre + "' is not unlocked");
            }
            // No más copias de las que el jugador tiene (que nunca superan maxCopias) (DT-14)
            if (entry.getCantidad() > poseida.getCantidad()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Card '" + nombre + "': " + entry.getCantidad() + " copies requested but you own "
                                + poseida.getCantidad());
            }
        }
    }

    private CartaCatalogo validateLider(UUID jugadorId, Faccion faccionMazo, Long liderId) {
        CartaCatalogo lider = catalogoRepo.findById(liderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Leader card not found"));

        if (lider.getTipo() != TipoCarta.LIDER) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Card '" + lider.getNombre() + "' is not a leader");
        }
        if (lider.getFaccion() != faccionMazo) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Leader '" + lider.getNombre() + "' does not belong to faction " + faccionMazo);
        }

        boolean unlocked = cartaJugadorRepo
                .findByJugadorIdAndCartaCatalogoIdIn(jugadorId, List.of(liderId))
                .stream().findFirst().isPresent();
        if (!unlocked) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Leader '" + lider.getNombre() + "' is not unlocked");
        }

        return lider;
    }

    private void addCartasToMazo(Mazo mazo, List<MazoCartaEntrada> entries) {
        List<Long> ids = entries.stream().map(MazoCartaEntrada::getCartaCatalogoId).toList();
        Map<Long, CartaCatalogo> cartaMap = catalogoRepo.findAllById(ids).stream()
                .collect(Collectors.toMap(CartaCatalogo::getId, c -> c));

        for (MazoCartaEntrada entry : entries) {
            MazoCarta mc = new MazoCarta();
            mc.setMazo(mazo);
            mc.setCartaCatalogo(cartaMap.get(entry.getCartaCatalogoId()));
            mc.setCantidad(entry.getCantidad());
            mazo.getCartas().add(mc);
        }
    }
}
