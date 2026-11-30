package com.arimar.gwent.ingameservice.repository;

import com.arimar.gwent.ingameservice.domain.enums.*;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.Mazo;
import com.arimar.gwent.ingameservice.entity.Partida;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consultas que Spring Data arma a partir del nombre del método o de JPQL: con Mockito no se prueban, y un nombre
 * mal escrito recién falla al arrancar la aplicación. Plan de tests de partidas, §7, más las de DT-16.
 *
 * <p>Usa H2 en memoria (scope test); application.yml fija el dialecto de MySQL, así que se pisa acá.
 */
@DataJpaTest
// H2 en modo MySQL: las entidades usan columnDefinition de MySQL ("tinyint(1) not null default 0") que H2 estándar rechaza
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:gwent;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@DisplayName("Repositorios (H2)")
class RepositoriosJpaTest {

    private static final UUID J1 = UUID.randomUUID();
    private static final UUID J2 = UUID.randomUUID();
    private static final UUID OTRO = UUID.randomUUID();

    @Autowired private TestEntityManager em;
    @Autowired private MazoRepository mazoRepo;
    @Autowired private PartidaRepository partidaRepo;
    @Autowired private CartaJugadorRepository cartaJugadorRepo;

    private Mazo mazo(UUID jugador, Faccion faccion, EstadoMazo estado, boolean archivado) {
        Mazo m = new Mazo();
        m.setJugadorId(jugador);
        m.setFaccion(faccion);
        m.setNombre("Mazo");
        m.setEstado(estado);
        if (archivado) m.setDeletedAt(LocalDateTime.now());
        return em.persist(m);
    }

    private Partida partida(UUID j1, Mazo m1, UUID j2, Mazo m2, EstadoPartida estado) {
        Partida p = new Partida();
        p.setJugadorUnoId(j1);
        p.setJugadorDosId(j2);
        p.setMazoJugadorUno(m1);
        p.setMazoJugadorDos(m2);
        p.setEstado(estado);
        p.setVidasJugadorUno(2);
        p.setVidasJugadorDos(2);
        return em.persist(p);
    }

    // ==================== MazoRepository (DT-16) ====================

    @Test
    @DisplayName("findByJugadorIdAndDeletedAtIsNull no devuelve los archivados ni los de otro jugador")
    void listadoSinArchivados() {
        Mazo visible = mazo(J1, Faccion.NILFGAARD, EstadoMazo.INACTIVO, false);
        mazo(J1, Faccion.NILFGAARD, EstadoMazo.INACTIVO, true);
        mazo(OTRO, Faccion.NILFGAARD, EstadoMazo.INACTIVO, false);

        assertThat(mazoRepo.findByJugadorIdAndDeletedAtIsNull(J1)).containsExactly(visible);
    }

    @Test
    @DisplayName("countByJugadorIdAndFaccionAndDeletedAtIsNull: los archivados no cuentan para el límite")
    void limiteSinArchivados() {
        mazo(J1, Faccion.NILFGAARD, EstadoMazo.INACTIVO, false);
        mazo(J1, Faccion.NILFGAARD, EstadoMazo.INACTIVO, true);
        mazo(J1, Faccion.NILFGAARD, EstadoMazo.INACTIVO, true);
        mazo(J1, Faccion.MONSTRUOS, EstadoMazo.INACTIVO, false);

        assertThat(mazoRepo.countByJugadorIdAndFaccionAndDeletedAtIsNull(J1, Faccion.NILFGAARD)).isEqualTo(1);
    }

    @Test
    @DisplayName("findByJugadorIdAndEstadoAndFaccionAndDeletedAtIsNull ignora un activo archivado")
    void activoSinArchivados() {
        mazo(J1, Faccion.NILFGAARD, EstadoMazo.ACTIVO, true);

        assertThat(mazoRepo.findByJugadorIdAndEstadoAndFaccionAndDeletedAtIsNull(
                J1, EstadoMazo.ACTIVO, Faccion.NILFGAARD)).isEmpty();
    }

    // ==================== CartaJugadorRepository (DT-17) ====================

    @Test
    @DisplayName("existsByJugadorId: false sin cartas, true con al menos una")
    void jugadorConCartas() {
        CartaCatalogo carta = new CartaCatalogo();
        carta.setNombre("Mercenario");
        carta.setFaccion(Faccion.NEUTRAL);
        carta.setTipo(TipoCarta.UNIDAD);
        carta.setHabilidad(HabilidadCarta.NINGUNA);
        carta.setMaxCopias(1);
        em.persist(carta);
        com.arimar.gwent.ingameservice.entity.CartaJugador cj = new com.arimar.gwent.ingameservice.entity.CartaJugador();
        cj.setJugadorId(J1);
        cj.setCartaCatalogo(carta);
        cj.setCantidad(1);
        em.persist(cj);

        assertThat(cartaJugadorRepo.existsByJugadorId(J1)).isTrue();
        assertThat(cartaJugadorRepo.existsByJugadorId(J2)).isFalse();
    }

    // ==================== PartidaRepository ====================

    @Test
    @DisplayName("existsByMazoJugadorUnoIdOrMazoJugadorDosId: detecta el mazo como J1, como J2 o no usado")
    void mazoUsadoEnPartida() {
        Mazo comoJ1 = mazo(J1, Faccion.NILFGAARD, EstadoMazo.ACTIVO, false);
        Mazo comoJ2 = mazo(J2, Faccion.MONSTRUOS, EstadoMazo.ACTIVO, false);
        Mazo sinUsar = mazo(J1, Faccion.SKELLIGE, EstadoMazo.ACTIVO, false);
        partida(J1, comoJ1, J2, comoJ2, EstadoPartida.TERMINADA);

        assertThat(partidaRepo.existsByMazoJugadorUnoIdOrMazoJugadorDosId(comoJ1.getId(), comoJ1.getId())).isTrue();
        assertThat(partidaRepo.existsByMazoJugadorUnoIdOrMazoJugadorDosId(comoJ2.getId(), comoJ2.getId())).isTrue();
        assertThat(partidaRepo.existsByMazoJugadorUnoIdOrMazoJugadorDosId(sinUsar.getId(), sinUsar.getId())).isFalse();
    }

    @Test
    @DisplayName("DJ-01/02/03 findActiveByJugadorId: no terminadas, como J1 o J2, solo del jugador")
    void partidasActivas() {
        Mazo m1 = mazo(J1, Faccion.NILFGAARD, EstadoMazo.ACTIVO, false);
        Mazo m2 = mazo(J2, Faccion.MONSTRUOS, EstadoMazo.ACTIVO, false);
        Mazo mo = mazo(OTRO, Faccion.SKELLIGE, EstadoMazo.ACTIVO, false);
        Partida enMulligan = partida(J1, m1, J2, m2, EstadoPartida.MULLIGAN);
        Partida enCurso = partida(J2, m2, J1, m1, EstadoPartida.EN_CURSO);
        partida(J1, m1, J2, m2, EstadoPartida.TERMINADA);
        partida(OTRO, mo, J2, m2, EstadoPartida.EN_CURSO);

        assertThat(partidaRepo.findActiveByJugadorId(EstadoPartida.TERMINADA, J1))
                .containsExactlyInAnyOrder(enMulligan, enCurso);
    }

    @Test
    @DisplayName("findPendientesDeNotificar: solo terminadas con el resultado pendiente (DT-11)")
    void pendientesDeNotificar() {
        Mazo m1 = mazo(J1, Faccion.NILFGAARD, EstadoMazo.ACTIVO, false);
        Mazo m2 = mazo(J2, Faccion.MONSTRUOS, EstadoMazo.ACTIVO, false);
        Partida pendiente = partida(J1, m1, J2, m2, EstadoPartida.TERMINADA);
        pendiente.setResultadoNotificado(false);
        Partida yaEnviada = partida(J2, m2, J1, m1, EstadoPartida.TERMINADA);
        yaEnviada.setResultadoNotificado(true);
        partida(J1, m1, J2, m2, EstadoPartida.TERMINADA);              // anterior al mecanismo: null
        Partida enCurso = partida(J1, m1, J2, m2, EstadoPartida.EN_CURSO);
        enCurso.setResultadoNotificado(false);
        em.flush();

        assertThat(partidaRepo.findPendientesDeNotificar(EstadoPartida.TERMINADA, J2)).containsExactly(pendiente);
        // marcarResultadoNotificado corre en su propia transacción (REQUIRES_NEW) y no ve los datos de este test, que
        // no se confirman: se prueba con transacciones reales en MarcarResultadoDespuesDelCommitTest.
    }

    @Test
    @DisplayName("Las columnas nuevas (lider_jugador_*, deleted_at) existen en el esquema que genera Hibernate")
    void columnasNuevas() {
        CartaCatalogo lider = new CartaCatalogo();
        lider.setNombre("Líder");
        lider.setFaccion(Faccion.NILFGAARD);
        lider.setTipo(TipoCarta.LIDER);
        lider.setHabilidad(HabilidadCarta.LIDER_DOUBLE_CAC);
        lider.setMaxCopias(1);
        em.persist(lider);
        Mazo m1 = mazo(J1, Faccion.NILFGAARD, EstadoMazo.ACTIVO, true);
        Mazo m2 = mazo(J2, Faccion.MONSTRUOS, EstadoMazo.ACTIVO, false);
        Partida p = partida(J1, m1, J2, m2, EstadoPartida.EN_CURSO);
        p.setLiderJugadorUno(lider);
        em.flush();
        em.clear();

        Partida leida = partidaRepo.findById(p.getId()).orElseThrow();
        assertThat(leida.getLiderJugadorUno().getId()).isEqualTo(lider.getId());
        assertThat(mazoRepo.findById(m1.getId()).orElseThrow().isArchivado()).isTrue();
    }
}
