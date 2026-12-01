package com.arimar.gwent.mcp.recursos;

import com.arimar.gwent.mcp.bff.BffClient;
import com.arimar.gwent.mcp.bff.dto.Dto.Carta;
import com.arimar.gwent.mcp.bff.dto.Dto.CartaJugador;
import com.arimar.gwent.mcp.texto.Formato;
import org.springaicommunity.mcp.annotation.McpResource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Resources MCP: documentos que Claude (o el usuario) puede leer cuando los necesita, sin que sean una acción.
 * A diferencia de una tool, el cliente decide cuándo cargarlos: por ejemplo, adjuntarlos al contexto antes de
 * empezar a jugar. Se identifican por una URI propia ({@code gwent://...}).
 */
@Component
public class Recursos {

    private final BffClient bff;
    private final String reglas;

    public Recursos(BffClient bff) {
        this.bff = bff;
        this.reglas = leer("mcp/reglas.md");
    }

    @McpResource(uri = "gwent://reglas", name = "reglas", title = "Reglas de Gwent MS",
            description = "Reglas del juego: rondas, vidas, filas, clima, habilidades, líder e ideas de estrategia.",
            mimeType = "text/markdown")
    public String reglas() {
        return reglas;
    }

    @McpResource(uri = "gwent://catalogo", name = "catalogo", title = "Catálogo de cartas",
            description = "Todas las cartas del juego por facción, con su habilidad explicada y cuántas copias tiene "
                    + "la cuenta de esta sesión.",
            mimeType = "text/plain")
    public String catalogo() {
        List<Carta> cartas = bff.get("/api/v1/cards", new ParameterizedTypeReference<List<Carta>>() { });
        Map<Long, Integer> copias = bff.get("/api/v1/players/me/cards", new ParameterizedTypeReference<List<CartaJugador>>() { })
                .stream().collect(Collectors.toMap(cj -> cj.carta().id(), CartaJugador::cantidad, Integer::sum));
        return Formato.catalogo(cartas, copias, "");
    }

    private static String leer(String ruta) {
        try {
            return new ClassPathResource(ruta).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer " + ruta + " del jar", e);
        }
    }
}
