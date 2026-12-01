package com.arimar.gwent.mcp.tools;

import com.arimar.gwent.mcp.bff.SesionJugador;
import com.arimar.gwent.mcp.config.GwentProperties;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

/**
 * Con qué cuenta juega esta instancia. Hace login si todavía no lo hizo, así que también sirve para comprobar que
 * la aplicación está levantada y que las credenciales configuradas funcionan.
 *
 * <p>Si algo falla, el método lanza {@link com.arimar.gwent.mcp.bff.BffException}: Spring AI la convierte en un
 * resultado con {@code isError: true} y el mensaje de la excepción, que es lo que Claude lee para entender qué pasó.
 */
@Component
public class SesionTool {

    private final SesionJugador sesion;
    private final GwentProperties props;

    public SesionTool(SesionJugador sesion, GwentProperties props) {
        this.sesion = sesion;
        this.props = props;
    }

    @McpTool(
            name = "ver_sesion",
            description = "Muestra con qué cuenta de Gwent MS juega este servidor (usuario y gameId#tag). "
                    + "Inicia sesión si todavía no lo hizo: sirve para comprobar que la aplicación está levantada "
                    + "y que la cuenta configurada funciona.",
            annotations = @McpTool.McpAnnotations(
                    title = "Ver sesión",
                    readOnlyHint = true,
                    destructiveHint = false,
                    idempotentHint = true,
                    openWorldHint = false))
    public String verSesion() {
        SesionJugador.Jugador j = sesion.jugador();
        return "Sesión activa como " + j.gameIdTag() + " (usuario '" + j.username() + "') en " + props.bffUrl() + ".";
    }
}
