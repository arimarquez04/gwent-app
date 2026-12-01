package com.arimar.gwent.mcp.bff;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/**
 * Lo que usan las tools para hablar con Gwent MS: pedidos autenticados con el token de {@link SesionJugador}.
 *
 * <p>Si el BFF responde 401 (token vencido o revocado), descarta la sesión, vuelve a hacer login y reintenta una
 * sola vez. Un segundo 401 ya es un error real y se devuelve.
 */
@Component
public class BffClient {

    private static final Logger log = LoggerFactory.getLogger(BffClient.class);

    private final BffHttp http;
    private final SesionJugador sesion;

    public BffClient(BffHttp http, SesionJugador sesion) {
        this.http = http;
        this.sesion = sesion;
    }

    public <T> T get(String path, ParameterizedTypeReference<T> tipo) {
        return conSesion(HttpMethod.GET, path, null, tipo);
    }

    public <T> T post(String path, Object body, ParameterizedTypeReference<T> tipo) {
        return conSesion(HttpMethod.POST, path, body, tipo);
    }

    public <T> T put(String path, Object body, ParameterizedTypeReference<T> tipo) {
        return conSesion(HttpMethod.PUT, path, body, tipo);
    }

    public <T> T patch(String path, Object body, ParameterizedTypeReference<T> tipo) {
        return conSesion(HttpMethod.PATCH, path, body, tipo);
    }

    public void delete(String path) {
        conSesion(HttpMethod.DELETE, path, null, new ParameterizedTypeReference<Object>() { });
    }

    private <T> T conSesion(HttpMethod method, String path, Object body, ParameterizedTypeReference<T> tipo) {
        // El token se pide fuera del try: si falla el login (clave incorrecta), ese 401 no debe disparar otro intento.
        String token = sesion.token();
        try {
            return http.exchange(method, path, body, token, tipo);
        } catch (BffException e) {
            if (e.status() != 401) {
                throw e;
            }
            log.info("El BFF rechazó el token (401) en {} {}: se vuelve a iniciar sesión y se reintenta", method, path);
            sesion.invalidar();
            return http.exchange(method, path, body, sesion.token(), tipo);
        }
    }
}
