package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.Apodos;
import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.BffFixtures;
import com.arimar.gwent.mcp.bff.SesionJugador;
import com.arimar.gwent.mcp.bff.dto.Dto.Partida;
import com.arimar.gwent.mcp.bff.dto.Dto.Solicitud;
import com.arimar.gwent.mcp.juego.Mesa;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import static com.arimar.gwent.mcp.bff.BffFixtures.URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("PartidaTools: el pedido que llega al BFF y la espera del turno")
class PartidaToolsTest {

    private final BffFixtures.BffSimulado bff = BffFixtures.bffSimulado(BffFixtures.props("Ari#0420", "secreta"));
    private final BffClient cliente = BffFixtures.clienteConSesion(bff);
    private final SesionJugador sesion = new SesionJugador(bff.http(), BffFixtures.props("Ari#0420", "secreta"), BffFixtures.JSON, Clock.systemUTC());
    private final PartidaTools tools;

    PartidaToolsTest() {
        // El apodo del rival ya está en caché, así los tests no tienen que declarar ese pedido
        Apodos apodos = new Apodos(cliente) {
            @Override public String de(String id) { return "Bea"; }
        };
        tools = new PartidaTools(cliente, sesion, apodos, Duration.ZERO);
    }

    private static String json(Object p) {
        try {
            return "{\"data\":" + BffFixtures.JSON.writeValueAsString(p) + "}";
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** La sesión del resultado (gameId#tag) hace un login propio: se declara al final, cuando se arma la mesa. */
    private void loginDeLaMesa() {
        bff.server().expect(requestTo(URL + "/api/v1/auth/login")).andRespond(withSuccess(
                BffFixtures.loginOk(BffFixtures.jwt("Ari", "0420", java.time.Instant.parse("2099-01-01T00:00:00Z"))), MediaType.APPLICATION_JSON));
    }

    @Test
    @DisplayName("jugar_carta: busca la partida en curso, completa la fila y devuelve la mesa nueva")
    void jugarCarta() {
        Partida antes = Mesa.nueva().miTurno().mano(Mesa.unidad(501, "Escudero", "CUERPO_A_CUERPO")).partida();
        Partida despues = Mesa.nueva().enCuerpoACuerpo(Mesa.unidad(501, "Escudero", "CUERPO_A_CUERPO")).partida();
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withSuccess(json(antes), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/7/jugar-carta")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"cartaPartidaId\":501,\"fila\":\"CUERPO_A_CUERPO\",\"reviveCartaId\":null,\"reviveFila\":null,\"targetCartaId\":null}"))
                .andRespond(withSuccess(json(despues), MediaType.APPLICATION_JSON));
        loginDeLaMesa();

        String texto = tools.jugarCarta(501L, null, null, null, null);

        assertThat(texto).contains("EN CURSO: turno de Bea").contains("cuerpo a cuerpo (5): Escudero 5 [id 501]");
        bff.server().verify();
    }

    @Test
    @DisplayName("jugar_carta: si los parámetros no cuadran, no llama al BFF y explica las opciones")
    void jugarCartaInvalida() {
        Partida p = Mesa.nueva().miTurno().mano(Mesa.unidad(812, "Batidor", "AGIL")).partida();
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withSuccess(json(p), MediaType.APPLICATION_JSON));
        bff.server().expect(never(), requestTo(URL + "/api/v1/partidas/7/jugar-carta"));

        assertThatThrownBy(() -> tools.jugarCarta(812L, null, null, null, null)).hasMessageContaining("es ágil");
        bff.server().verify();
    }

    @Test
    @DisplayName("esperar_turno: consulta hasta que le toca y devuelve la mesa con las jugadas")
    void esperarTurno() {
        Partida rival = Mesa.nueva().mano(Mesa.unidad(501, "Escudero", "CUERPO_A_CUERPO")).partida();
        Partida mia = Mesa.nueva().miTurno().mano(Mesa.unidad(501, "Escudero", "CUERPO_A_CUERPO")).partida();
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withSuccess(json(rival), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/7")).andRespond(withSuccess(json(rival), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/7")).andRespond(withSuccess(json(mia), MediaType.APPLICATION_JSON));
        loginDeLaMesa();

        String texto = tools.esperarTurno(10);

        assertThat(texto).contains("TE TOCA JUGAR").contains("jugar_carta cartaId=501");
        bff.server().verify();
    }

    @Test
    @DisplayName("si la partida terminó mientras jugaba el rival, esperar_turno muestra el resultado (no 'no tenés partida')")
    void terminoMientrasEsperaba() {
        Partida enCurso = Mesa.nueva().miTurno().mano(Mesa.unidad(501, "Escudero", "CUERPO_A_CUERPO")).partida();
        Partida terminada = Mesa.nueva().estado("TERMINADA").partida();
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withSuccess(json(enCurso), MediaType.APPLICATION_JSON));
        loginDeLaMesa();
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        bff.server().expect(requestTo(URL + "/api/v1/solicitudes/enviadas")).andRespond(withSuccess(json(List.of()), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/7")).andRespond(withSuccess(json(terminada), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/7")).andRespond(withSuccess(json(terminada), MediaType.APPLICATION_JSON));

        tools.esperarTurno(10);                       // la sesión ve la partida 7 en curso
        String despues = tools.esperarTurno(10);      // terminó: /activa da 404
        assertThatThrownBy(() -> tools.pasarRonda())   // y una acción explica que ya terminó
                .hasMessageContaining("La partida 7 ya terminó");

        assertThat(despues).startsWith("Partida 7 — ronda 1 — TERMINADA");
        bff.server().verify();
    }

    private static Solicitud enviado() {
        return new Solicitud(20, Mesa.YO, Mesa.RIVAL, 18, null, "PENDIENTE", null, "2026-12-01T00:00:00");
    }

    @Test
    @DisplayName("esperar_turno con un desafío enviado pendiente: espera a que lo acepten y devuelve la mesa")
    void esperaQueAceptenElDesafio() {
        Partida mia = Mesa.nueva().mulliganPendiente().mano(Mesa.unidad(501, "Escudero", "CUERPO_A_CUERPO")).partida();
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        bff.server().expect(requestTo(URL + "/api/v1/solicitudes/enviadas")).andRespond(withSuccess(json(List.of(enviado())), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        bff.server().expect(requestTo(URL + "/api/v1/solicitudes/enviadas")).andRespond(withSuccess(json(List.of(enviado())), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withSuccess(json(mia), MediaType.APPLICATION_JSON));
        loginDeLaMesa();

        assertThat(tools.esperarTurno(10)).contains("MULLIGAN: podés cambiar hasta 2 cartas");
        bff.server().verify();
    }

    @Test
    @DisplayName("esperar_turno: si rechazan o cancelan el desafío mientras espera, lo dice")
    void desafioRechazadoMientrasEsperaba() {
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        bff.server().expect(requestTo(URL + "/api/v1/solicitudes/enviadas")).andRespond(withSuccess(json(List.of(enviado())), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        bff.server().expect(requestTo(URL + "/api/v1/solicitudes/enviadas")).andRespond(withSuccess(json(List.of()), MediaType.APPLICATION_JSON));

        assertThat(tools.esperarTurno(10)).contains("ya no está pendiente");
        bff.server().verify();
    }

    @Test
    @DisplayName("sin partida en curso: las acciones lo explican como error")
    void sinPartida() {
        bff.server().expect(requestTo(URL + "/api/v1/partidas/activa")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> tools.pasarRonda()).hasMessageContaining("No tenés ninguna partida en curso");
        bff.server().verify();
    }
}
