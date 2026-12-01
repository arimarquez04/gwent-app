package com.arimar.gwent.mcp.bff;

import com.arimar.gwent.mcp.config.GwentProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static com.arimar.gwent.mcp.bff.BffFixtures.URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("BffHttp: respuestas y errores del BFF")
class BffHttpTest {

    private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

    private final BffFixtures.BffSimulado bff = BffFixtures.bffSimulado(BffFixtures.props("u", "p"));

    @AfterEach
    void limpiar() {
        MDC.clear();
    }

    @Test
    @DisplayName("devuelve solo el data del GenericResponseDTO y manda el token")
    void desenvuelveData() {
        bff.server().expect(requestTo(URL + "/api/x")).andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer tok"))
                .andRespond(withSuccess("{\"serviceOrigin\":\"bff\",\"status\":200,\"data\":{\"nombre\":\"Mazo A\"}}", MediaType.APPLICATION_JSON));

        Map<String, Object> data = bff.http().exchange(HttpMethod.GET, "/api/x", null, "tok", MAPA);

        assertThat(data).containsEntry("nombre", "Mazo A");
        bff.server().verify();
    }

    @Test
    @DisplayName("un 204 devuelve null; sin token no manda Authorization")
    void sinContenido() {
        bff.server().expect(requestTo(URL + "/api/x")).andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withNoContent());

        assertThat(bff.http().exchange(HttpMethod.DELETE, "/api/x", null, null, MAPA)).isNull();
    }

    @Test
    @DisplayName("un error trae el message y el serviceOrigin del ErrorDTO")
    void errorDto() {
        bff.server().expect(requestTo(URL + "/api/x")).andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"serviceOrigin\":\"ingame-service\",\"status\":422,\"message\":\"No es tu turno\"}"));

        assertThatThrownBy(() -> bff.http().exchange(HttpMethod.POST, "/api/x", Map.of(), "tok", MAPA))
                .isInstanceOfSatisfying(BffException.class, e -> {
                    assertThat(e.status()).isEqualTo(422);
                    assertThat(e.getMessage()).isEqualTo("No es tu turno");
                    assertThat(e.servicioOrigen()).isEqualTo("ingame-service");
                });
    }

    @Test
    @DisplayName("un ErrorDTO dentro de data también se lee")
    void errorDtoEnvuelto() {
        bff.server().expect(requestTo(URL + "/api/x")).andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\":409,\"data\":{\"message\":\"Ya tenés 3 mazos de esa facción\"}}"));

        assertThatThrownBy(() -> bff.http().exchange(HttpMethod.POST, "/api/x", Map.of(), "tok", MAPA))
                .hasMessage("Ya tenés 3 mazos de esa facción");
    }

    @Test
    @DisplayName("sin cuerpo legible, un mensaje según el status")
    void errorSinCuerpo() {
        bff.server().expect(requestTo(URL + "/api/x")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> bff.http().exchange(HttpMethod.GET, "/api/x", null, "tok", MAPA))
                .isInstanceOfSatisfying(BffException.class, e -> {
                    assertThat(e.status()).isEqualTo(401);
                    assertThat(e.getMessage()).isEqualTo("La sesión no es válida o venció.");
                });
    }

    @Test
    @DisplayName("X-Correlation-Id: el del MDC si hay, si no uno nuevo con prefijo mcp-")
    void correlationId() {
        // MockRestServiceServer pide declarar todas las expectativas antes del primer pedido
        bff.server().expect(requestTo(URL + "/api/a")).andExpect(header("X-Correlation-Id", "abc123"))
                .andRespond(withNoContent());
        bff.server().expect(requestTo(URL + "/api/b"))
                .andExpect(request -> assertThat(request.getHeaders().getFirst("X-Correlation-Id")).matches("mcp-[0-9a-f]{8}"))
                .andRespond(withNoContent());

        MDC.put("correlationId", "abc123");
        bff.http().exchange(HttpMethod.GET, "/api/a", null, null, MAPA);
        MDC.clear();
        bff.http().exchange(HttpMethod.GET, "/api/b", null, null, MAPA);

        bff.server().verify();
    }

    @Test
    @DisplayName("sin conexión: status 0 y un mensaje que dice cómo levantar la aplicación")
    void sinConexion() {
        // Puerto 1: nada escucha ahí, la conexión se rechaza enseguida
        BffHttp http = new BffHttp(RestClient.builder(), new ObjectMapper(), new GwentProperties("http://localhost:1", "u", "p"));

        assertThatThrownBy(() -> http.exchange(HttpMethod.GET, "/api/x", null, null, MAPA))
                .isInstanceOfSatisfying(BffException.class, e -> {
                    assertThat(e.status()).isEqualTo(BffException.SIN_CONEXION);
                    assertThat(e.getMessage()).contains("http://localhost:1").contains("start.ps1");
                });
    }
}
