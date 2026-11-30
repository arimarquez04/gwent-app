package com.arimar.gwent.ingameservice.service;

import com.arimar.gwent.ingameservice.config.MazoReglasConfig;
import com.arimar.gwent.ingameservice.domain.enums.EstadoMazo;
import com.arimar.gwent.ingameservice.domain.enums.Faccion;
import com.arimar.gwent.ingameservice.domain.enums.FilaCarta;
import com.arimar.gwent.ingameservice.dto.CreateMazoRequest;
import com.arimar.gwent.ingameservice.dto.MazoCartaEntrada;
import com.arimar.gwent.ingameservice.dto.MazoDTO;
import com.arimar.gwent.ingameservice.dto.UpdateMazoRequest;
import com.arimar.gwent.ingameservice.entity.CartaCatalogo;
import com.arimar.gwent.ingameservice.entity.CartaJugador;
import com.arimar.gwent.ingameservice.entity.Mazo;
import com.arimar.gwent.ingameservice.repository.CartaCatalogoRepository;
import com.arimar.gwent.ingameservice.repository.CartaJugadorRepository;
import com.arimar.gwent.ingameservice.repository.MazoRepository;
import com.arimar.gwent.ingameservice.repository.PartidaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.arimar.gwent.ingameservice.support.GameAsserts.assertStatus;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY;

/**
 * DT-14: las copias de cada carta en el mazo se validan contra la colección; el mínimo de unidades es configurable
 * y se revalida al activar y al jugar.
 */
@DisplayName("MazoService — copias y mínimo de unidades (DT-14)")
class MazoServiceCopiasTest {

    private final MazoRepository mazoRepo = mock(MazoRepository.class);
    private final CartaCatalogoRepository catalogoRepo = mock(CartaCatalogoRepository.class);
    private final CartaJugadorRepository cartaJugadorRepo = mock(CartaJugadorRepository.class);
    private final MazoReglasConfig reglas = new MazoReglasConfig();
    private final MazoService service = new MazoService(mazoRepo, catalogoRepo, cartaJugadorRepo,
            mock(PartidaRepository.class), mock(CartaJugadorService.class), reglas);

    /** Catálogo y colección de J1: id de carta → copias poseídas. */
    private final Map<Long, CartaCatalogo> catalogo = new HashMap<>();
    private final Map<Long, Integer> coleccion = new HashMap<>();

    private final CartaCatalogo soldado = enCatalogo(unidad("Soldado", FilaCarta.CUERPO_A_CUERPO, 4), 3);
    private final CartaCatalogo arquero = enCatalogo(unidad("Arquero", FilaCarta.DISTANCIA, 3), 2);
    private final CartaCatalogo escarcha = enCatalogo(clima("Escarcha", FilaCarta.CUERPO_A_CUERPO), 1);

    {
        reglas.setMinUnidades(5);
        when(mazoRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(catalogoRepo.findAllById(any())).thenAnswer(inv -> {
            List<CartaCatalogo> encontradas = new ArrayList<>();
            for (Long id : inv.<Iterable<Long>>getArgument(0)) {
                if (catalogo.containsKey(id) && !encontradas.contains(catalogo.get(id))) encontradas.add(catalogo.get(id));
            }
            return encontradas;
        });
        when(cartaJugadorRepo.findByJugadorIdAndCartaCatalogoIdIn(eq(J1), anyList())).thenAnswer(inv -> {
            List<CartaJugador> poseidas = new ArrayList<>();
            for (Long id : inv.<List<Long>>getArgument(1)) {
                if (coleccion.containsKey(id)) {
                    CartaJugador cj = new CartaJugador();
                    cj.setJugadorId(J1);
                    cj.setCartaCatalogo(catalogo.get(id));
                    cj.setCantidad(coleccion.get(id));
                    poseidas.add(cj);
                }
            }
            return poseidas;
        });
    }

    private CartaCatalogo enCatalogo(CartaCatalogo carta, int copiasPoseidas) {
        carta.setFaccion(Faccion.NEUTRAL);
        carta.setMaxCopias(3);
        catalogo.put(carta.getId(), carta);
        coleccion.put(carta.getId(), copiasPoseidas);
        return carta;
    }

    private static MazoCartaEntrada entrada(CartaCatalogo carta, int cantidad) {
        MazoCartaEntrada e = new MazoCartaEntrada();
        e.setCartaCatalogoId(carta.getId());
        e.setCantidad(cantidad);
        return e;
    }

    private static MazoCartaEntrada entrada(Long id, int cantidad) {
        MazoCartaEntrada e = new MazoCartaEntrada();
        e.setCartaCatalogoId(id);
        e.setCantidad(cantidad);
        return e;
    }

    private MazoDTO crear(MazoCartaEntrada... entradas) {
        CreateMazoRequest req = new CreateMazoRequest();
        req.setNombre("Mazo");
        req.setFaccion(Faccion.NILFGAARD);
        req.setCardEntries(new ArrayList<>(List.of(entradas)));
        return service.createMazo(J1, req);
    }

    private Mazo guardado(EstadoMazo estado, Object... cartasYCantidades) {
        Mazo m = mazo(J1, null);
        m.setEstado(estado);
        for (int i = 0; i < cartasYCantidades.length; i += 2) {
            conCartas(m, (CartaCatalogo) cartasYCantidades[i], (Integer) cartasYCantidades[i + 1]);
        }
        when(mazoRepo.findById(m.getId())).thenReturn(Optional.of(m));
        return m;
    }

    @Nested
    @DisplayName("Al guardar (crear / editar)")
    class AlGuardar {

        @Test
        @DisplayName("Hasta las copias poseídas → OK")
        void hastaLasPoseidas() {
            MazoDTO dto = crear(entrada(soldado, 3), entrada(arquero, 2));

            assertThat(dto.getTotalUnidades()).isEqualTo(5);
        }

        @Test
        @DisplayName("Más copias de las poseídas → 422 con el detalle")
        void masDeLasPoseidas() {
            assertStatus(() -> crear(entrada(soldado, 4)), UNPROCESSABLE_ENTITY,
                    "Card 'Soldado': 4 copies requested but you own 3");
        }

        @Test
        @DisplayName("Cantidad 0 o negativa → 422")
        void cantidadNoPositiva() {
            assertStatus(() -> crear(entrada(soldado, 0)), UNPROCESSABLE_ENTITY, "must be at least 1");
            assertStatus(() -> crear(entrada(soldado, -5)), UNPROCESSABLE_ENTITY, "must be at least 1");
        }

        @Test
        @DisplayName("La misma carta dos veces → 422 (antes un 404 engañoso)")
        void cartaRepetida() {
            assertStatus(() -> crear(entrada(soldado, 1), entrada(soldado, 1)), UNPROCESSABLE_ENTITY,
                    "appears more than once");
        }

        @Test
        @DisplayName("Entrada sin cartaCatalogoId → 422")
        void sinId() {
            assertStatus(() -> crear(entrada((Long) null, 1)), UNPROCESSABLE_ENTITY, "cartaCatalogoId is required");
        }

        @Test
        @DisplayName("Editar un mazo activo por debajo del mínimo lo pasa a INACTIVO (no rechaza)")
        void editarActivoLoDesactiva() {
            Mazo m = guardado(EstadoMazo.ACTIVO, soldado, 3, arquero, 2);
            UpdateMazoRequest req = new UpdateMazoRequest();
            req.setCardEntries(new ArrayList<>(List.of(entrada(soldado, 3))));

            MazoDTO dto = service.updateMazo(J1, m.getId(), req);

            assertThat(dto.getEstado()).isEqualTo(EstadoMazo.INACTIVO);
        }

        @Test
        @DisplayName("Editar un mazo activo que sigue en regla lo deja ACTIVO")
        void editarActivoEnRegla() {
            Mazo m = guardado(EstadoMazo.ACTIVO, soldado, 3, arquero, 2);
            UpdateMazoRequest req = new UpdateMazoRequest();
            req.setCardEntries(new ArrayList<>(List.of(entrada(soldado, 3), entrada(arquero, 2), entrada(escarcha, 1))));

            assertThat(service.updateMazo(J1, m.getId(), req).getEstado()).isEqualTo(EstadoMazo.ACTIVO);
        }
    }

    @Nested
    @DisplayName("Al activar y al jugar (problemaParaJugar)")
    class AlActivar {

        @Test
        @DisplayName("El mínimo de unidades sale de la configuración")
        void minimoConfigurable() {
            Mazo m = guardado(EstadoMazo.INACTIVO, soldado, 3, arquero, 1);

            assertStatus(() -> service.setActiveMazo(J1, m.getId()), UNPROCESSABLE_ENTITY,
                    "needs at least 5 unit cards (has 4)");

            reglas.setMinUnidades(4);
            assertThat(service.setActiveMazo(J1, m.getId()).getEstado()).isEqualTo(EstadoMazo.ACTIVO);
        }

        @Test
        @DisplayName("Los climas y especiales no cuentan como unidades")
        void soloUnidades() {
            Mazo m = guardado(EstadoMazo.INACTIVO, soldado, 3, escarcha, 1);

            assertThat(service.problemaParaJugar(m)).hasValueSatisfying(p -> assertThat(p).contains("has 3"));
        }

        @Test
        @DisplayName("Un mazo guardado antes de validar copias no se puede activar")
        void mazoViejoInvalido() {
            Mazo m = guardado(EstadoMazo.INACTIVO, soldado, 22);

            assertStatus(() -> service.setActiveMazo(J1, m.getId()), UNPROCESSABLE_ENTITY,
                    "card 'Soldado' has 22 copies in the deck but you own 3");
        }

        @Test
        @DisplayName("Un mazo en regla no tiene problemas para jugar")
        void enRegla() {
            Mazo m = guardado(EstadoMazo.ACTIVO, soldado, 3, arquero, 2);

            assertThat(service.problemaParaJugar(m)).isEmpty();
        }

        @Test
        @DisplayName("El valor por defecto del mínimo, sin configuración, es 22 (el de diseño)")
        void valorPorDefecto() {
            assertThat(new MazoReglasConfig().getMinUnidades()).isEqualTo(22);
        }
    }
}
