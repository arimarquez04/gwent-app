package com.arimar.gwent.mcp.bff;

import com.arimar.gwent.mcp.bff.dto.Dto.Perfil;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Apodo de cada jugador a partir de su id (los desafíos y las partidas solo traen UUIDs). Consulta
 * GET /api/players/{id} y guarda el resultado: un apodo puede cambiar, pero para mostrar alcanza.
 */
@Component
public class Apodos {

    private final BffClient bff;
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public Apodos(BffClient bff) {
        this.bff = bff;
    }

    public String de(String jugadorId) {
        if (jugadorId == null) return "?";
        return cache.computeIfAbsent(jugadorId, id -> {
            try {
                Perfil p = bff.get("/api/players/" + id, new ParameterizedTypeReference<Perfil>() { });
                return p != null && p.apodo() != null ? p.apodo() : "jugador " + id.substring(0, 8);
            } catch (BffException e) {
                return "jugador " + id.substring(0, Math.min(8, id.length()));
            }
        });
    }

    public Map<String, String> de(Collection<String> ids) {
        Map<String, String> resultado = new LinkedHashMap<>();
        ids.forEach(id -> resultado.put(id, de(id)));
        return resultado;
    }
}
