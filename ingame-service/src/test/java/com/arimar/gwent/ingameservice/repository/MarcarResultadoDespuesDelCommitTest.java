package com.arimar.gwent.ingameservice.repository;

import com.arimar.gwent.ingameservice.domain.enums.EstadoMazo;
import com.arimar.gwent.ingameservice.domain.enums.EstadoPartida;
import com.arimar.gwent.ingameservice.domain.enums.Faccion;
import com.arimar.gwent.ingameservice.entity.Mazo;
import com.arimar.gwent.ingameservice.entity.Partida;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ResultadoPartidaNotifier marca el resultado como notificado desde {@code afterCommit}, cuando la transacción de la
 * partida ya terminó. Con la propagación por defecto, el UPDATE intentaba sumarse a esa transacción cerrada y fallaba
 * ("Executing an update/delete query"): el resultado quedaba pendiente y se reenviaba en el pedido siguiente.
 * Este test usa transacciones reales (no la que @DataJpaTest abre y deshace en cada test).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:gwent_aftercommit;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("marcarResultadoNotificado después del commit (DT-11)")
class MarcarResultadoDespuesDelCommitTest {

    @Autowired private PartidaRepository partidaRepo;
    @Autowired private MazoRepository mazoRepo;
    @Autowired private PlatformTransactionManager txManager;

    private Long partidaTerminadaPendiente() {
        return new TransactionTemplate(txManager).execute(s -> {
            UUID j1 = UUID.randomUUID(), j2 = UUID.randomUUID();
            Partida p = new Partida();
            p.setJugadorUnoId(j1);
            p.setJugadorDosId(j2);
            p.setMazoJugadorUno(mazoRepo.save(mazo(j1)));
            p.setMazoJugadorDos(mazoRepo.save(mazo(j2)));
            p.setEstado(EstadoPartida.TERMINADA);
            p.setVidasJugadorUno(0);
            p.setVidasJugadorDos(1);
            p.setResultadoNotificado(false);
            return partidaRepo.save(p).getId();
        });
    }

    private static Mazo mazo(UUID jugador) {
        Mazo m = new Mazo();
        m.setJugadorId(jugador);
        m.setFaccion(Faccion.NILFGAARD);
        m.setNombre("Mazo");
        m.setEstado(EstadoMazo.ACTIVO);
        return m;
    }

    @Test
    @DisplayName("el UPDATE llamado desde afterCommit se guarda")
    void marcaDesdeAfterCommit() {
        Long id = partidaTerminadaPendiente();

        new TransactionTemplate(txManager).executeWithoutResult(s ->
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        partidaRepo.marcarResultadoNotificado(id);
                    }
                }));

        TransactionTemplate lectura = new TransactionTemplate(txManager);
        Partida p = lectura.execute(s -> partidaRepo.findById(id).orElseThrow());
        assertThat(p.getResultadoNotificado()).isTrue();
        List<Partida> pendientes = lectura.execute(s -> partidaRepo.findPendientesDeNotificar(EstadoPartida.TERMINADA, p.getJugadorUnoId()));
        assertThat(pendientes).as("ya no se reintenta").isEmpty();
    }
}
