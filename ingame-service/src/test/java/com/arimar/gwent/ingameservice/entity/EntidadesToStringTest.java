package com.arimar.gwent.ingameservice.entity;

import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.domain.enums.ZonaCarta;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Las entidades con relaciones bidireccionales (Partida ↔ CartaPartida / Ronda, Mazo ↔ MazoCarta) usan @Data:
 * sin excluir la referencia de vuelta, toString/equals/hashCode entraban en recursión infinita (DT-19).
 */
@DisplayName("Entidades: toString, equals y hashCode sin recursión")
class EntidadesToStringTest {

    @Test
    @DisplayName("Partida con cartas y rondas")
    void partidaConCartasYRondas() {
        Partida p = partidaEnCurso();
        CartaPartida cp = carta(p, J1, unidad("Soldado", FilaCarta.CUERPO_A_CUERPO, 4), ZonaCarta.MANO, null);
        Ronda r = new Ronda();
        r.setPartida(p);
        p.getRondas().add(r);

        assertThatCode(() -> {
            p.toString();
            cp.toString();
            r.toString();
            p.hashCode();
            cp.hashCode();
            r.hashCode();
        }).doesNotThrowAnyException();
        assertThat(cp.toString()).contains("Soldado");
    }

    @Test
    @DisplayName("Mazo con cartas")
    void mazoConCartas() {
        Mazo m = conCartas(mazo(J1, null), unidad("Soldado", FilaCarta.CUERPO_A_CUERPO, 4), 3);
        MazoCarta mc = m.getCartas().get(0);

        assertThatCode(() -> {
            m.toString();
            mc.toString();
            m.hashCode();
            mc.hashCode();
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Dos cartas iguales salvo la partida son equals (la referencia de vuelta no participa)")
    void equalsIgnoraLaPartida() {
        Partida p = partidaEnCurso();
        CartaPartida a = carta(p, J1, unidad("Soldado", FilaCarta.CUERPO_A_CUERPO, 4), ZonaCarta.MANO, null);
        CartaPartida b = new CartaPartida();
        b.setId(a.getId());
        b.setJugadorId(a.getJugadorId());
        b.setCartaCatalogo(a.getCartaCatalogo());
        b.setZona(a.getZona());
        b.setPartida(partidaEnCurso());

        assertThat(a).isEqualTo(b);
    }
}
