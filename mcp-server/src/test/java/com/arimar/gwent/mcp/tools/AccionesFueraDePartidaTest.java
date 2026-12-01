package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.Apodos;
import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.BffFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

import java.util.List;

import static com.arimar.gwent.mcp.bff.BffFixtures.URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Las tools de la fase 3 arman bien el pedido al BFF. Se verifica el JSON que sale, contra un BFF simulado
 * (MockRestServiceServer): las reglas del juego las valida el backend y ya tienen sus propios tests.
 */
@DisplayName("Tools de acción fuera de la partida: el pedido que llega al BFF")
class AccionesFueraDePartidaTest {

    private static final String CARTA_1 = "{\"id\":1,\"nombre\":\"Escudero\",\"faccion\":\"REINO_DEL_NORTE\",\"tipo\":\"UNIDAD\",\"fila\":\"CUERPO_A_CUERPO\",\"fuerza\":5,\"habilidad\":\"NINGUNA\",\"esHeroe\":false,\"maxCopias\":3}";
    private static final String CARTA_2 = "{\"id\":2,\"nombre\":\"Bardo\",\"faccion\":\"NEUTRAL\",\"tipo\":\"UNIDAD\",\"fila\":\"DISTANCIA\",\"fuerza\":2,\"habilidad\":\"CUERNO_DEL_COMANDANTE\",\"esHeroe\":false,\"maxCopias\":1}";
    private static final String MAZO = "{\"data\":{\"id\":18,\"nombre\":\"Muralla\",\"faccion\":\"REINO_DEL_NORTE\",\"estado\":\"INACTIVO\",\"lider\":null,"
            + "\"cartas\":[{\"cartaCatalogoId\":1,\"cantidad\":3,\"carta\":" + CARTA_1 + "}],\"totalUnidades\":3}}";

    private final BffFixtures.BffSimulado bff = BffFixtures.bffSimulado(BffFixtures.props("Ari#0420", "secreta"));
    private final BffClient cliente = BffFixtures.clienteConSesion(bff);

    private static String json(String data) {
        return "{\"data\":" + data + "}";
    }

    @Test
    @DisplayName("desbloquear_cartas: un pedido por copia (el backend rechaza ids repetidos) y el resumen final")
    void desbloquearVariasCopias() {
        bff.server().expect(requestTo(URL + "/api/v1/cards")).andRespond(withSuccess(json("[" + CARTA_1 + "," + CARTA_2 + "]"), MediaType.APPLICATION_JSON));
        for (int i = 0; i < 2; i++) {
            bff.server().expect(requestTo(URL + "/api/v1/players/me/cards")).andExpect(method(HttpMethod.POST))
                    .andExpect(content().json("{\"cardIds\":[1,2]}"))
                    .andRespond(withSuccess(json("[]"), MediaType.APPLICATION_JSON));
        }
        bff.server().expect(requestTo(URL + "/api/v1/players/me/cards")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(json("[{\"id\":9,\"cantidad\":2,\"carta\":" + CARTA_1 + "},{\"id\":10,\"cantidad\":1,\"carta\":" + CARTA_2 + "}]"), MediaType.APPLICATION_JSON));

        String texto = new ColeccionTools(cliente).desbloquearCartas(List.of(1L, 2L, 1L), 2);

        assertThat(texto).contains("[id 1] Escudero: 2 de 3").contains("[id 2] Bardo: 1 de 1 (completa)");
        bff.server().verify();
    }

    @Test
    @DisplayName("desbloquear_cartas: un id que no existe se explica sin desbloquear nada")
    void desbloquearInexistente() {
        bff.server().expect(requestTo(URL + "/api/v1/cards")).andRespond(withSuccess(json("[" + CARTA_1 + "]"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> new ColeccionTools(cliente).desbloquearCartas(List.of(1L, 99L), 1))
                .hasMessageContaining("no existen en el catálogo: [99]");
        bff.server().verify();
    }

    @Test
    @DisplayName("crear_mazo: normaliza la facción y manda las cartas como cardEntries")
    void crearMazo() {
        bff.server().expect(requestTo(URL + "/api/v1/players/me/mazos")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"nombre\":\"Muralla\",\"faccion\":\"REINO_DEL_NORTE\",\"liderId\":74,"
                        + "\"cardEntries\":[{\"cartaCatalogoId\":1,\"cantidad\":3}]}"))
                .andRespond(withSuccess(MAZO, MediaType.APPLICATION_JSON));

        String texto = new MazoTools(cliente).crearMazo(" Muralla ", "reino del norte", List.of(new CartaEnMazo(1, 3)), 74L);

        assertThat(texto).contains("Mazo creado.").contains("[id 18] Muralla").contains("le faltan 19 unidades");
        bff.server().verify();
    }

    @Test
    @DisplayName("crear_mazo: una carta repetida o con 0 copias se rechaza antes de llamar al BFF")
    void crearMazoInvalido() {
        MazoTools tools = new MazoTools(cliente);

        assertThatThrownBy(() -> tools.crearMazo("X", "MONSTRUOS", List.of(new CartaEnMazo(1, 1), new CartaEnMazo(1, 2)), null))
                .hasMessageContaining("más de una vez");
        assertThatThrownBy(() -> tools.crearMazo("X", "MONSTRUOS", List.of(new CartaEnMazo(1, 0)), null))
                .hasMessageContaining("al menos 1 copia");
        assertThatThrownBy(() -> tools.crearMazo("X", "NEUTRAL", List.of(new CartaEnMazo(1, 1)), null))
                .as("no hay mazos neutrales").hasMessageContaining("no es un valor válido");
    }

    @Test
    @DisplayName("editar_mazo: quitarLider manda liderId = -1 y deja nombre y cartas en null (sin cambios)")
    void editarQuitandoLider() {
        bff.server().expect(requestTo(URL + "/api/v1/players/me/mazos/18")).andExpect(method(HttpMethod.PUT))
                .andExpect(content().json("{\"nombre\":null,\"liderId\":-1,\"cardEntries\":null}", true))
                .andRespond(withSuccess(MAZO, MediaType.APPLICATION_JSON));

        assertThat(new MazoTools(cliente).editarMazo(18L, null, null, true, null)).contains("Mazo actualizado.");
        bff.server().verify();
    }

    @Test
    @DisplayName("editar_mazo: sin nada que cambiar no llama al BFF")
    void editarSinCambios() {
        assertThatThrownBy(() -> new MazoTools(cliente).editarMazo(18L, " ", null, false, null))
                .hasMessageContaining("No se indicó nada para cambiar");
    }

    @Test
    @DisplayName("aceptar_desafio: manda el mazo y devuelve el id de la partida creada")
    void aceptarDesafio() {
        bff.server().expect(requestTo(URL + "/api/v1/solicitudes/5/aceptar")).andExpect(content().json("{\"mazoId\":18}"))
                .andRespond(withSuccess(json("{\"id\":5,\"jugadorCreadorId\":\"bea-uuid\",\"jugadorOponenteId\":\"ari-uuid\","
                        + "\"mazoCreadorId\":30,\"mazoOponenteId\":18,\"estado\":\"ACEPTADA\",\"partidaId\":41}"), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/players/bea-uuid"))
                .andRespond(withSuccess(json("{\"userId\":\"bea-uuid\",\"apodo\":\"Bea\"}"), MediaType.APPLICATION_JSON));

        String texto = new DesafioTools(cliente, new Apodos(cliente)).aceptarDesafio(5L, 18L);

        assertThat(texto).contains("empezó la partida 41 contra Bea").contains("mulligan");
        bff.server().verify();
    }
}
