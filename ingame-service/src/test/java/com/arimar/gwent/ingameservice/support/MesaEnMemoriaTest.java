package com.arimar.gwent.ingameservice.support;

import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.domain.enums.ZonaCarta;
import com.arimar.gwent.ingameservice.entity.CartaPartida;
import com.arimar.gwent.ingameservice.entity.Partida;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Comprueba que el repositorio en memoria se comporta como lo necesitan los tests de servicios. */
@DisplayName("MesaEnMemoria (infraestructura de test)")
class MesaEnMemoriaTest {

    private final MesaEnMemoria mesa = new MesaEnMemoria();
    private final Partida partida = partidaEnCurso();

    @Test
    @DisplayName("Filtra por partida, jugador y zona")
    void filtraPorPartidaJugadorYZona() {
        CartaPartida manoJ1 = mesa.poner(partida, J1, unidad("A", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.MANO, null);
        mesa.poner(partida, J1, unidad("B", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.MAZO, null);
        mesa.poner(partida, J2, unidad("C", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.MANO, null);
        mesa.poner(partidaEnCurso(), J1, unidad("D", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.MANO, null);

        List<CartaPartida> resultado = mesa.repo.findByPartidaAndJugadorIdAndZona(partida, J1, ZonaCarta.MANO);

        assertThat(resultado).containsExactly(manoJ1);
    }

    @Test
    @DisplayName("Devuelve listas mutables (el mulligan hace remove/add sobre ellas)")
    void devuelveListasMutables() {
        mesa.poner(partida, J1, unidad("A", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.MANO, null);

        List<CartaPartida> mano = mesa.repo.findByPartidaAndJugadorIdAndZona(partida, J1, ZonaCarta.MANO);
        mano.remove(0);

        assertThat(mano).isEmpty();
        assertThat(mesa.en(J1, ZonaCarta.MANO)).hasSize(1);
    }

    @Test
    @DisplayName("Un cambio de zona en la instancia se ve en la consulta siguiente")
    void cambioDeZonaVisible() {
        CartaPartida carta = mesa.poner(partida, J1, unidad("A", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.MANO, null);

        carta.setZona(ZonaCarta.CAMPO);

        assertThat(mesa.repo.findByPartidaAndJugadorIdAndZona(partida, J1, ZonaCarta.CAMPO)).containsExactly(carta);
        assertThat(mesa.repo.findByPartidaAndJugadorIdAndZona(partida, J1, ZonaCarta.MANO)).isEmpty();
    }

    @Test
    @DisplayName("save registra cartas nuevas una sola vez y les asigna id")
    void saveRegistraUnaVez() {
        CartaPartida nueva = new CartaPartida();
        nueva.setPartida(partida);
        nueva.setJugadorId(J2);
        nueva.setCartaCatalogo(unidad("Nueva", FilaCarta.ASEDIO, 2));
        nueva.setZona(ZonaCarta.MAZO);

        mesa.repo.save(nueva);
        mesa.repo.saveAll(List.of(nueva));

        assertThat(nueva.getId()).isNotNull();
        assertThat(mesa.todas()).containsOnlyOnce(nueva);
        assertThat(mesa.repo.findById(nueva.getId())).containsSame(nueva);
    }

    @Test
    @DisplayName("findByPartidaAndJugadorId devuelve todas las zonas del jugador")
    void porJugadorTodasLasZonas() {
        mesa.poner(partida, J1, unidad("A", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.MANO, null);
        mesa.poner(partida, J1, unidad("B", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.CEMENTERIO, null);
        mesa.poner(partida, J2, unidad("C", FilaCarta.CUERPO_A_CUERPO, 1), ZonaCarta.MANO, null);

        assertThat(mesa.repo.findByPartidaAndJugadorId(partida, J1)).hasSize(2);
    }

    @Test
    @DisplayName("poner también agrega la carta a partida.getCartas()")
    void ponerAgregaAPartida() {
        CartaPartida carta = mesa.poner(partida, J1, clima("Escarcha", FilaCarta.CUERPO_A_CUERPO), ZonaCarta.CAMPO,
                FilaCarta.CUERPO_A_CUERPO);

        assertThat(partida.getCartas()).containsExactly(carta);
    }
}
