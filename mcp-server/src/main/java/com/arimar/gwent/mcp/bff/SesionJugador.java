package com.arimar.gwent.mcp.bff;

import com.arimar.gwent.mcp.config.GwentProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

/**
 * La sesión de la cuenta con la que juega esta instancia del servidor MCP.
 *
 * <p>Hace login la primera vez que se necesita un token (no al arrancar: así el servidor responde aunque la
 * aplicación esté caída, y {@code ping} sigue funcionando). Guarda el token en memoria y lee del JWT quién es el
 * jugador. Si el token venció (o está por vencer), vuelve a hacer login solo.
 *
 * <p>Es {@code synchronized}: Claude puede llamar varias tools a la vez y no tiene sentido hacer dos logins.
 */
@Component
public class SesionJugador {

    private static final Logger log = LoggerFactory.getLogger(SesionJugador.class);
    /** Margen para no usar un token que vence en medio de un pedido. */
    private static final long MARGEN_SEGUNDOS = 30;

    private final BffHttp http;
    private final GwentProperties props;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    private String token;
    private Jugador jugador;
    private Instant vence;

    public SesionJugador(BffHttp http, GwentProperties props, ObjectMapper objectMapper, Clock clock) {
        this.http = http;
        this.props = props;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Quién es el jugador de la sesión, según los claims del JWT. */
    public record Jugador(String userId, String username, String gameId, String tag) {
        public String gameIdTag() {
            return gameId + "#" + tag;
        }
    }

    /** Respuesta de POST /api/v1/auth/login (TokenResponse de gwent-contracts). */
    record TokenResponse(String accessToken, String tokenType, Long expiresIn) {
    }

    /** Un token válido: el actual, o uno nuevo si no hay o está por vencer. */
    public synchronized String token() {
        if (token == null || Instant.now(clock).isAfter(vence.minusSeconds(MARGEN_SEGUNDOS))) {
            login();
        }
        return token;
    }

    /** El jugador de la sesión (hace login si todavía no lo hizo). */
    public synchronized Jugador jugador() {
        token();
        return jugador;
    }

    /** Descarta el token actual: el próximo {@link #token()} hace login de nuevo (se usa ante un 401). */
    public synchronized void invalidar() {
        token = null;
        jugador = null;
        vence = null;
    }

    private void login() {
        if (!props.tieneCredenciales()) {
            throw new BffException(401,
                    "Este servidor MCP no tiene cuenta configurada. Hay que registrarlo con las variables de entorno "
                            + "GWENT_IDENTIFIER (usuario, email o gameId#tag) y GWENT_PASSWORD.", null);
        }
        TokenResponse respuesta;
        try {
            respuesta = http.exchange(HttpMethod.POST, "/api/v1/auth/login",
                    Map.of("identifier", props.identifier(), "password", props.password()),
                    null, new ParameterizedTypeReference<TokenResponse>() { });
        } catch (BffException e) {
            if (e.status() == 401) {
                throw new BffException(401, "No se pudo iniciar sesión con la cuenta configurada (GWENT_IDENTIFIER = "
                        + props.identifier() + "): usuario o clave incorrectos.", e.servicioOrigen());
            }
            throw e;
        }
        if (respuesta == null || respuesta.accessToken() == null) {
            throw new BffException(502, "El login no devolvió un token.", null);
        }
        token = respuesta.accessToken();
        leerClaims(token);
        log.info("Sesión iniciada como {} (vence {})", jugador.gameIdTag(), vence);
    }

    /** El payload del JWT es JSON en base64url: no hace falta validar la firma, eso lo hace cada servicio. */
    private void leerClaims(String jwt) {
        String[] partes = jwt.split("\\.");
        if (partes.length < 2) {
            throw new BffException(502, "El token recibido no es un JWT.", null);
        }
        try {
            JsonNode claims = objectMapper.readTree(Base64.getUrlDecoder().decode(partes[1]));
            jugador = new Jugador(
                    claims.path("userId").asText(claims.path("sub").asText(null)),
                    claims.path("username").asText(null),
                    claims.path("gameId").asText(null),
                    claims.path("tag").asText(null));
            vence = claims.has("exp") ? Instant.ofEpochSecond(claims.get("exp").asLong()) : Instant.now(clock).plusSeconds(3600);
        } catch (java.io.IOException | IllegalArgumentException e) {
            throw new BffException(502, "No se pudo leer el token recibido: " + e.getMessage(), null);
        }
    }
}
