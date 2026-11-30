package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.domain.enums.Faccion;
import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.domain.enums.HabilidadCarta;
import com.arimar.gwent.ingameservice.domain.enums.TipoCarta;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.CartaJugador;
import com.arimar.gwent.ingameservice.repository.CartaCatalogoRepository;
import com.arimar.gwent.ingameservice.repository.CartaJugadorRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/** DT-17: colección inicial automática (neutrales con sus copias máximas + un líder por facción). */
@DisplayName("CartaJugadorService — colección inicial (DT-17)")
class CartaJugadorServiceColeccionInicialTest {

    private final CartaJugadorRepository cartaJugadorRepo = mock(CartaJugadorRepository.class);
    private final CartaCatalogoRepository catalogoRepo = mock(CartaCatalogoRepository.class);
    private final CartaJugadorService service = new CartaJugadorService(cartaJugadorRepo, catalogoRepo);

    // Catálogo de prueba
    private final CartaCatalogo neutralUnidad = conCopias(catalogo("Mercenario", Faccion.NEUTRAL, TipoCarta.UNIDAD,
            FilaCarta.CUERPO_A_CUERPO, 5, HabilidadCarta.NINGUNA, false), 3);
    private final CartaCatalogo neutralClima = clima("Escarcha", FilaCarta.CUERPO_A_CUERPO);
    private final CartaCatalogo neutralEspecial = especial("Señuelo", HabilidadCarta.DECOY);
    private final CartaCatalogo neutralBorrada = borrada(especial("Retirada", HabilidadCarta.SCORCH));
    private final CartaCatalogo unidadDeFaccion = unidad("Soldado", FilaCarta.CUERPO_A_CUERPO, 4);
    private final CartaCatalogo liderNilfA = lider(Faccion.NILFGAARD, HabilidadCarta.LIDER_DOUBLE_CAC);
    private final CartaCatalogo liderNilfB = lider(Faccion.NILFGAARD, HabilidadCarta.LIDER_REVEAL_HAND);
    private final CartaCatalogo liderMonstruos = lider(Faccion.MONSTRUOS, HabilidadCarta.LIDER_DOUBLE_SPIES);

    {
        when(catalogoRepo.findAll()).thenReturn(new ArrayList<>(List.of(neutralUnidad, neutralClima, neutralEspecial,
                neutralBorrada, unidadDeFaccion, liderNilfB, liderNilfA, liderMonstruos)));
        when(catalogoRepo.findAllById(any())).thenReturn(List.of());
        when(cartaJugadorRepo.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static CartaCatalogo conCopias(CartaCatalogo c, int copias) {
        c.setMaxCopias(copias);
        return c;
    }

    private static CartaCatalogo borrada(CartaCatalogo c) {
        c.setDeletedAt(LocalDateTime.now());
        return c;
    }

    @SuppressWarnings("unchecked")
    private List<CartaJugador> otorgadas() {
        ArgumentCaptor<List<CartaJugador>> captor = ArgumentCaptor.forClass(List.class);
        verify(cartaJugadorRepo).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Jugador sin cartas: recibe las neutrales (no borradas) con sus copias máximas")
    void neutrales() {
        service.asegurarColeccionInicial(J1);

        List<CartaJugador> cartas = otorgadas();
        assertThat(cartas).allSatisfy(cj -> assertThat(cj.getJugadorId()).isEqualTo(J1));
        assertThat(cartas).filteredOn(cj -> cj.getCartaCatalogo().getFaccion() == Faccion.NEUTRAL)
                .extracting(cj -> cj.getCartaCatalogo().getNombre(), CartaJugador::getCantidad)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("Mercenario", 3),
                        org.assertj.core.groups.Tuple.tuple("Escarcha", 1),
                        org.assertj.core.groups.Tuple.tuple("Señuelo", 1));
    }

    @Test
    @DisplayName("Recibe un líder por facción: el de id más bajo")
    void unLiderPorFaccion() {
        service.asegurarColeccionInicial(J1);

        assertThat(otorgadas()).filteredOn(cj -> cj.getCartaCatalogo().getTipo() == TipoCarta.LIDER)
                .extracting(CartaJugador::getCartaCatalogo)
                .containsExactlyInAnyOrder(liderNilfA, liderMonstruos);
    }

    @Test
    @DisplayName("No recibe unidades de facción ni cartas borradas del catálogo")
    void noRecibeOtras() {
        service.asegurarColeccionInicial(J1);

        assertThat(otorgadas()).extracting(CartaJugador::getCartaCatalogo)
                .doesNotContain(unidadDeFaccion, neutralBorrada, liderNilfB);
    }

    @Test
    @DisplayName("Si el jugador ya tiene cartas, no otorga nada")
    void yaTieneCartas() {
        when(cartaJugadorRepo.existsByJugadorId(J1)).thenReturn(true);

        service.asegurarColeccionInicial(J1);

        verify(cartaJugadorRepo, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("Consultar la colección por primera vez otorga la inicial")
    void alConsultar() {
        service.getMyCards(J1);

        verify(cartaJugadorRepo).saveAll(anyList());
    }

    @Test
    @DisplayName("Un jugador nuevo que usa primero el desbloqueo libre igual recibe la colección inicial")
    void alDesbloquear() {
        service.unlockCards(J1, List.of());

        verify(cartaJugadorRepo, atLeastOnce()).existsByJugadorId(J1);
        verify(cartaJugadorRepo, atLeast(1)).saveAll(anyList());
        assertThat(otorgadasPrimera()).isNotEmpty();
    }

    @SuppressWarnings("unchecked")
    private List<CartaJugador> otorgadasPrimera() {
        ArgumentCaptor<List<CartaJugador>> captor = ArgumentCaptor.forClass(List.class);
        verify(cartaJugadorRepo, atLeastOnce()).saveAll(captor.capture());
        return captor.getAllValues().get(0);
    }
}
