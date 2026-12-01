package com.arimar.gwent.mcp.bff;

import com.arimar.gwent.mcp.config.GwentProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;

/**
 * Piezas comunes de los tests del cliente del BFF: un BFF simulado con MockRestServiceServer (intercepta el
 * RestClient, no abre puertos), JWT de prueba y un reloj que se puede adelantar.
 */
public final class BffFixtures {

    public static final String URL = "http://bff.test";
    /** Como el de Spring Boot: ignora los campos que no están en los records (el BFF manda más de los que se usan). */
    public static final ObjectMapper JSON = new ObjectMapper()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private BffFixtures() {
    }

    /** BffHttp conectado a un MockRestServiceServer. */
    public record BffSimulado(BffHttp http, MockRestServiceServer server) {
    }

    public static BffSimulado bffSimulado(GwentProperties props) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new BffSimulado(new BffHttp(builder, JSON, props), server);
    }

    public static GwentProperties props(String identifier, String password) {
        return new GwentProperties(URL, identifier, password);
    }

    /** Un JWT con los claims que firma auth-service (la firma no importa: el MCP no la valida). */
    public static String jwt(String gameId, String tag, Instant vence) {
        String payload = "{\"sub\":\"3f2a9c1e-1111-2222-3333-444455556666\",\"userId\":\"3f2a9c1e-1111-2222-3333-444455556666\","
                + "\"username\":\"tester\",\"gameId\":\"" + gameId + "\",\"tag\":\"" + tag + "\",\"exp\":" + vence.getEpochSecond() + "}";
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        return b64.encodeToString("{\"alg\":\"RS256\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".firma";
    }

    /** Respuesta de login como la arma el BFF: GenericResponseDTO con un TokenResponse en data. */
    public static String loginOk(String token) {
        return "{\"serviceOrigin\":\"bff-service\",\"status\":200,\"data\":{\"accessToken\":\"" + token
                + "\",\"tokenType\":\"Bearer\",\"expiresIn\":3600}}";
    }

    /**
     * BffClient con sesión de la cuenta "Ari#0420": declara en el servidor simulado el login que va a hacer el
     * primer pedido. Las expectativas del test se declaran después de llamar a este método.
     */
    public static BffClient clienteConSesion(BffSimulado bff) {
        String token = jwt("Ari", "0420", Instant.parse("2099-01-01T00:00:00Z"));
        bff.server().expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(URL + "/api/v1/auth/login"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(loginOk(token),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        SesionJugador sesion = new SesionJugador(bff.http(), props("Ari#0420", "secreta"), JSON, Clock.systemUTC());
        return new BffClient(bff.http(), sesion);
    }

    /** Reloj que los tests pueden adelantar. */
    public static final class RelojMovil extends Clock {
        private Instant ahora;

        RelojMovil(Instant inicio) {
            this.ahora = inicio;
        }

        void adelantar(long segundos) {
            ahora = ahora.plusSeconds(segundos);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return ahora; }
    }
}
