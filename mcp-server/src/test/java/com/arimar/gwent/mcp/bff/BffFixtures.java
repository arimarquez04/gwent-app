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
final class BffFixtures {

    static final String URL = "http://bff.test";
    /** Como el de Spring Boot: ignora los campos que no están en los records (el BFF manda más de los que se usan). */
    static final ObjectMapper JSON = new ObjectMapper()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private BffFixtures() {
    }

    /** BffHttp conectado a un MockRestServiceServer. */
    record BffSimulado(BffHttp http, MockRestServiceServer server) {
    }

    static BffSimulado bffSimulado(GwentProperties props) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new BffSimulado(new BffHttp(builder, JSON, props), server);
    }

    static GwentProperties props(String identifier, String password) {
        return new GwentProperties(URL, identifier, password);
    }

    /** Un JWT con los claims que firma auth-service (la firma no importa: el MCP no la valida). */
    static String jwt(String gameId, String tag, Instant vence) {
        String payload = "{\"sub\":\"3f2a9c1e-1111-2222-3333-444455556666\",\"userId\":\"3f2a9c1e-1111-2222-3333-444455556666\","
                + "\"username\":\"tester\",\"gameId\":\"" + gameId + "\",\"tag\":\"" + tag + "\",\"exp\":" + vence.getEpochSecond() + "}";
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        return b64.encodeToString("{\"alg\":\"RS256\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".firma";
    }

    /** Respuesta de login como la arma el BFF: GenericResponseDTO con un TokenResponse en data. */
    static String loginOk(String token) {
        return "{\"serviceOrigin\":\"bff-service\",\"status\":200,\"data\":{\"accessToken\":\"" + token
                + "\",\"tokenType\":\"Bearer\",\"expiresIn\":3600}}";
    }

    /** Reloj que los tests pueden adelantar. */
    static final class RelojMovil extends Clock {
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
