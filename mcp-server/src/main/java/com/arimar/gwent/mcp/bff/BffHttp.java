package com.arimar.gwent.mcp.bff;

import com.arimar.gwent.mcp.config.GwentProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Llamadas HTTP al BFF, sin noción de sesión: recibe el token (o null) en cada pedido.
 *
 * <ul>
 *   <li>Respuesta correcta: el BFF envuelve todo en {@code GenericResponseDTO}; se devuelve solo su {@code data}.
 *       Un 204 devuelve null.</li>
 *   <li>Error: el BFF responde un {@code ErrorDTO} (a veces dentro de {@code data}); se lanza {@link BffException}
 *       con su {@code message}. Sin conexión, el status es {@link BffException#SIN_CONEXION}.</li>
 *   <li>Cada pedido lleva {@code X-Correlation-Id}: el del MDC si la tool ya puso uno, o uno nuevo con prefijo
 *       {@code mcp-}. Con ese id se sigue la acción de Claude en los logs de todos los servicios.</li>
 * </ul>
 */
@Component
public class BffHttp {

    private static final Logger log = LoggerFactory.getLogger(BffHttp.class);
    static final String CORRELATION_HEADER = "X-Correlation-Id";
    static final String MDC_CORRELATION = "correlationId";

    private static final Map<Integer, String> MENSAJE_POR_STATUS = Map.of(
            400, "El pedido tiene datos inválidos.",
            401, "La sesión no es válida o venció.",
            403, "No tenés permiso para esa acción.",
            404, "No existe lo que se buscó.",
            409, "La acción choca con el estado actual.",
            422, "La acción no es válida en este momento.",
            502, "Un servicio interno de Gwent MS falló.",
            503, "Un servicio interno de Gwent MS no está disponible.");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String bffUrl;

    public BffHttp(RestClient.Builder builder, ObjectMapper objectMapper, GwentProperties props) {
        this.restClient = builder.baseUrl(props.bffUrl()).build();
        this.objectMapper = objectMapper;
        this.bffUrl = props.bffUrl();
    }

    /**
     * Ejecuta un pedido y devuelve el {@code data} de la respuesta convertido a {@code tipo}.
     *
     * @param token Bearer token del jugador, o null para endpoints públicos (login)
     */
    public <T> T exchange(HttpMethod method, String path, Object body, String token, ParameterizedTypeReference<T> tipo) {
        String correlationId = correlationId();
        long t0 = System.nanoTime();
        try {
            RestClient.RequestBodySpec spec = restClient.method(method)
                    .uri(path)
                    .accept(MediaType.APPLICATION_JSON)
                    .header(CORRELATION_HEADER, correlationId);
            if (token != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }
            if (body != null) {
                spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
            }
            return spec.exchange((request, response) -> {
                HttpStatusCode status = response.getStatusCode();
                String texto = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
                long ms = (System.nanoTime() - t0) / 1_000_000;
                if (status.is2xxSuccessful()) {
                    log.info("[{}] BFF {} {} -> {} ({} ms)", correlationId, method, path, status.value(), ms);
                    return leerData(texto, tipo);
                }
                BffException error = traducirError(status.value(), texto);
                log.warn("[{}] BFF {} {} -> {} ({} ms): {}", correlationId, method, path, status.value(), ms, error.getMessage());
                throw error;
            });
        } catch (ResourceAccessException e) {
            log.warn("[{}] BFF {} {} -> sin conexión: {}", correlationId, method, path, e.getMessage());
            throw new BffException(BffException.SIN_CONEXION,
                    "No hay conexión con Gwent MS en " + bffUrl + ". ¿Está levantada la aplicación? "
                            + "(se levanta con scripts\\start.ps1)", null);
        }
    }

    private <T> T leerData(String texto, ParameterizedTypeReference<T> tipo) {
        if (texto.isBlank()) {
            return null;
        }
        try {
            JsonNode raiz = objectMapper.readTree(texto);
            JsonNode data = raiz.has("data") ? raiz.get("data") : raiz;
            if (data == null || data.isNull()) {
                return null;
            }
            return objectMapper.readerFor(objectMapper.getTypeFactory().constructType(tipo.getType())).readValue(data);
        } catch (java.io.IOException e) {
            throw new BffException(500, "El BFF respondió algo que no se pudo leer: " + e.getMessage(), null);
        }
    }

    /** Arma la BffException con el mensaje del ErrorDTO, o uno genérico según el status si no hay cuerpo legible. */
    BffException traducirError(int status, String texto) {
        String mensaje = null;
        String origen = null;
        if (!texto.isBlank()) {
            try {
                JsonNode raiz = objectMapper.readTree(texto);
                JsonNode error = raiz.has("message") ? raiz : raiz.path("data");
                mensaje = textoONull(error.path("message"));
                origen = textoONull(error.path("serviceOrigin"));
            } catch (java.io.IOException ignorado) {
                // cuerpo que no es JSON: se usa el mensaje genérico
            }
        }
        if (mensaje == null) {
            mensaje = MENSAJE_POR_STATUS.getOrDefault(status, "Error " + status + " del BFF.");
        }
        return new BffException(status, mensaje, origen);
    }

    private static String textoONull(JsonNode nodo) {
        return nodo.isMissingNode() || nodo.isNull() || nodo.asText().isBlank() ? null : nodo.asText();
    }

    private static String correlationId() {
        String id = MDC.get(MDC_CORRELATION);
        return id != null ? id : "mcp-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
