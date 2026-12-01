package com.arimar.gwent.mcp.bff;

/**
 * Error al hablar con el BFF, ya traducido a un mensaje que Claude pueda entender y usar para corregirse.
 *
 * @see BffHttp
 */
public class BffException extends RuntimeException {

    /** Sin respuesta HTTP (el BFF no está levantado, timeout de conexión). */
    public static final int SIN_CONEXION = 0;

    private final int status;
    private final String servicioOrigen;

    public BffException(int status, String mensaje, String servicioOrigen) {
        super(mensaje);
        this.status = status;
        this.servicioOrigen = servicioOrigen;
    }

    /** Código HTTP de la respuesta, o {@link #SIN_CONEXION}. */
    public int status() {
        return status;
    }

    /** Servicio interno que originó el error (auth-service, ingame-service…), si el ErrorDTO lo trae. */
    public String servicioOrigen() {
        return servicioOrigen;
    }
}
