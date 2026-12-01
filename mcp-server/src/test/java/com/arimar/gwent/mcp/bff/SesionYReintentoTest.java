package com.arimar.gwent.mcp.bff;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.Map;

import static com.arimar.gwent.mcp.bff.BffFixtures.URL;
import static com.arimar.gwent.mcp.bff.BffFixtures.jwt;
import static com.arimar.gwent.mcp.bff.BffFixtures.loginOk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("SesionJugador y BffClient: login, vencimiento y reintento ante 401")
class SesionYReintentoTest {

    private static final Instant AHORA = Instant.parse("2026-11-30T20:00:00Z");
    private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };
    private static final String LOGIN = URL + "/api/v1/auth/login";
    private static final String PERFIL = URL + "/api/players/me";

    private final BffFixtures.RelojMovil reloj = new BffFixtures.RelojMovil(AHORA);

    private SesionJugador sesion(BffFixtures.BffSimulado bff, String identifier, String password) {
        return new SesionJugador(bff.http(), BffFixtures.props(identifier, password), BffFixtures.JSON, reloj);
    }

    @Test
    @DisplayName("sin credenciales configuradas: error que explica qué variables faltan, sin llamar al BFF")
    void sinCredenciales() {
        var bff = BffFixtures.bffSimulado(BffFixtures.props(null, null));
        bff.server().expect(never(), requestTo(LOGIN));

        assertThatThrownBy(() -> sesion(bff, null, "").token())
                .hasMessageContaining("GWENT_IDENTIFIER").hasMessageContaining("GWENT_PASSWORD");
        bff.server().verify();
    }

    @Test
    @DisplayName("hace login una sola vez, con las credenciales configuradas, y lee el jugador del JWT")
    void loginUnaVez() {
        var bff = BffFixtures.bffSimulado(BffFixtures.props("Ari#0420", "secreta"));
        String token = jwt("Ari", "0420", AHORA.plusSeconds(3600));
        bff.server().expect(requestTo(LOGIN)).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"identifier\":\"Ari#0420\",\"password\":\"secreta\"}"))
                .andRespond(withSuccess(loginOk(token), MediaType.APPLICATION_JSON));
        SesionJugador sesion = sesion(bff, "Ari#0420", "secreta");

        assertThat(sesion.token()).isEqualTo(token);
        assertThat(sesion.token()).as("el segundo pedido reutiliza el token").isEqualTo(token);
        assertThat(sesion.jugador().gameIdTag()).isEqualTo("Ari#0420");
        assertThat(sesion.jugador().username()).isEqualTo("tester");
        bff.server().verify();
    }

    @Test
    @DisplayName("si el token está por vencer, vuelve a hacer login")
    void tokenVencido() {
        var bff = BffFixtures.bffSimulado(BffFixtures.props("Ari#0420", "secreta"));
        String primero = jwt("Ari", "0420", AHORA.plusSeconds(600));
        String segundo = jwt("Ari", "0420", AHORA.plusSeconds(4200));
        bff.server().expect(requestTo(LOGIN)).andRespond(withSuccess(loginOk(primero), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(LOGIN)).andRespond(withSuccess(loginOk(segundo), MediaType.APPLICATION_JSON));
        SesionJugador sesion = sesion(bff, "Ari#0420", "secreta");

        assertThat(sesion.token()).isEqualTo(primero);
        reloj.adelantar(580); // a 20 s del vencimiento: dentro del margen de 30 s
        assertThat(sesion.token()).isEqualTo(segundo);
        bff.server().verify();
    }

    @Test
    @DisplayName("credenciales incorrectas: el mensaje dice qué cuenta falló (sin mostrar la clave)")
    void credencialesIncorrectas() {
        var bff = BffFixtures.bffSimulado(BffFixtures.props("Ari#0420", "mala"));
        bff.server().expect(requestTo(LOGIN)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"Credenciales invalidas\"}"));

        assertThatThrownBy(() -> sesion(bff, "Ari#0420", "mala").token())
                .hasMessageContaining("Ari#0420").hasMessageContaining("incorrectos").hasMessageNotContaining("mala");
    }

    @Test
    @DisplayName("BffClient: ante un 401 vuelve a hacer login y reintenta una vez")
    void reintentaTras401() {
        var bff = BffFixtures.bffSimulado(BffFixtures.props("Ari#0420", "secreta"));
        String viejo = jwt("Ari", "0420", AHORA.plusSeconds(3600));
        String nuevo = jwt("Ari", "0420", AHORA.plusSeconds(7200));
        bff.server().expect(requestTo(LOGIN)).andRespond(withSuccess(loginOk(viejo), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(PERFIL)).andExpect(header("Authorization", "Bearer " + viejo))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        bff.server().expect(requestTo(LOGIN)).andRespond(withSuccess(loginOk(nuevo), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(PERFIL)).andExpect(header("Authorization", "Bearer " + nuevo))
                .andRespond(withSuccess("{\"data\":{\"apodo\":\"Ari\"}}", MediaType.APPLICATION_JSON));
        BffClient cliente = new BffClient(bff.http(), sesion(bff, "Ari#0420", "secreta"));

        assertThat(cliente.get("/api/players/me", MAPA)).containsEntry("apodo", "Ari");
        bff.server().verify();
    }

    @Test
    @DisplayName("BffClient: un segundo 401 ya es un error; los otros errores no reintentan")
    void noReintentaDeMas() {
        var bff = BffFixtures.bffSimulado(BffFixtures.props("Ari#0420", "secreta"));
        String token = jwt("Ari", "0420", AHORA.plusSeconds(3600));
        bff.server().expect(requestTo(LOGIN)).andRespond(withSuccess(loginOk(token), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(PERFIL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        bff.server().expect(requestTo(LOGIN)).andRespond(withSuccess(loginOk(token), MediaType.APPLICATION_JSON));
        bff.server().expect(requestTo(PERFIL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        bff.server().expect(requestTo(URL + "/api/v1/partidas/1/pasar")).andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                .contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"No es tu turno\"}"));
        BffClient cliente = new BffClient(bff.http(), sesion(bff, "Ari#0420", "secreta"));

        assertThatThrownBy(() -> cliente.get("/api/players/me", MAPA))
                .isInstanceOfSatisfying(BffException.class, e -> assertThat(e.status()).isEqualTo(401));
        assertThatThrownBy(() -> cliente.post("/api/v1/partidas/1/pasar", null, MAPA)).hasMessage("No es tu turno");
        bff.server().verify();
    }
}
