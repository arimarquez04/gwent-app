package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.domain.enums.EstadoMazo;
import com.arimar.gwent.ingameservice.domain.enums.Faccion;
import com.arimar.gwent.ingameservice.dto.CreateMazoRequest;
import com.arimar.gwent.ingameservice.dto.UpdateMazoRequest;
import com.arimar.gwent.ingameservice.entity.Mazo;
import com.arimar.gwent.ingameservice.repository.CartaCatalogoRepository;
import com.arimar.gwent.ingameservice.repository.CartaJugadorRepository;
import com.arimar.gwent.ingameservice.repository.MazoRepository;
import com.arimar.gwent.ingameservice.repository.PartidaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.arimar.gwent.ingameservice.support.GameAsserts.assertStatus;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.J1;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.mazo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** DT-16: borrar un mazo usado en partidas lo archiva; los archivados no existen para la API ni para el límite. */
@DisplayName("MazoService — borrado y mazos archivados (DT-16)")
class MazoServiceArchivadoTest {

    private final MazoRepository mazoRepo = mock(MazoRepository.class);
    private final PartidaRepository partidaRepo = mock(PartidaRepository.class);
    private final MazoService service = new MazoService(mazoRepo, mock(CartaCatalogoRepository.class),
            mock(CartaJugadorRepository.class), partidaRepo, mock(CartaJugadorService.class),
            new com.arimar.gwent.ingameservice.config.MazoReglasConfig());

    {
        when(mazoRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private Mazo registrado(Mazo m) {
        when(mazoRepo.findById(m.getId())).thenReturn(Optional.of(m));
        return m;
    }

    private Mazo archivado() {
        Mazo m = registrado(mazo(J1, null));
        m.setDeletedAt(LocalDateTime.now());
        m.setEstado(EstadoMazo.INACTIVO);
        return m;
    }

    @Test
    @DisplayName("Un mazo nunca usado en partidas se borra físicamente")
    void borraSiNoSeUso() {
        Mazo m = registrado(mazo(J1, null));
        when(partidaRepo.existsByMazoJugadorUnoIdOrMazoJugadorDosId(m.getId(), m.getId())).thenReturn(false);

        service.deleteMazo(J1, m.getId());

        verify(mazoRepo).delete(m);
        assertThat(m.isArchivado()).isFalse();
    }

    @Test
    @DisplayName("Un mazo usado en una partida se archiva: deletedAt, INACTIVO, sin delete físico")
    void archivaSiSeUso() {
        Mazo m = registrado(mazo(J1, null));   // ACTIVO
        when(partidaRepo.existsByMazoJugadorUnoIdOrMazoJugadorDosId(m.getId(), m.getId())).thenReturn(true);

        service.deleteMazo(J1, m.getId());

        verify(mazoRepo, never()).delete(any());
        verify(mazoRepo).save(m);
        assertThat(m.isArchivado()).isTrue();
        assertThat(m.getEstado()).isEqualTo(EstadoMazo.INACTIVO);
    }

    @Test
    @DisplayName("Un mazo archivado es 404 para consultar, editar, activar y volver a borrar")
    void archivadoEs404() {
        Mazo m = archivado();

        assertStatus(() -> service.getMazoById(J1, m.getId()), NOT_FOUND, "Deck not found");
        assertStatus(() -> service.updateMazo(J1, m.getId(), new UpdateMazoRequest()), NOT_FOUND, "Deck not found");
        assertStatus(() -> service.setActiveMazo(J1, m.getId()), NOT_FOUND, "Deck not found");
        assertStatus(() -> service.deleteMazo(J1, m.getId()), NOT_FOUND, "Deck not found");
        verify(mazoRepo, never()).delete(any());
    }

    @Test
    @DisplayName("El listado usa la consulta que excluye archivados")
    void listadoSinArchivados() {
        Mazo visible = mazo(J1, null);
        when(mazoRepo.findByJugadorIdAndDeletedAtIsNull(J1)).thenReturn(List.of(visible));

        assertThat(service.getMazos(J1)).extracting("id").containsExactly(visible.getId());
    }

    @Test
    @DisplayName("El límite de 3 por facción cuenta solo los no archivados")
    void limiteSinArchivados() {
        CreateMazoRequest req = new CreateMazoRequest();
        req.setNombre("Nuevo");
        req.setFaccion(Faccion.NILFGAARD);
        when(mazoRepo.countByJugadorIdAndFaccionAndDeletedAtIsNull(J1, Faccion.NILFGAARD)).thenReturn(2L);

        assertThat(service.createMazo(J1, req).getNombre()).isEqualTo("Nuevo");

        when(mazoRepo.countByJugadorIdAndFaccionAndDeletedAtIsNull(J1, Faccion.NILFGAARD)).thenReturn(3L);
        assertStatus(() -> service.createMazo(J1, req), CONFLICT, "Deck limit reached");
    }
}
