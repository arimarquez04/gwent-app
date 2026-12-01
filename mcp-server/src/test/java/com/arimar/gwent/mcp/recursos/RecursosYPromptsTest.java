package com.arimar.gwent.mcp.recursos;

import com.arimar.gwent.mcp.bff.BffFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Resources y prompts")
class RecursosYPromptsTest {

    @Test
    @DisplayName("gwent://reglas sale del jar y trae las reglas que confirma el backend")
    void reglas() {
        Recursos recursos = new Recursos(BffFixtures.clienteConSesion(BffFixtures.bffSimulado(BffFixtures.props("u", "p"))));

        assertThat(recursos.reglas())
                .startsWith("# Reglas de Gwent MS")
                .contains("roba 10 cartas", "cambiar hasta 2", "En un empate pierden una vida los dos",
                        "Después de la ronda 1 cada jugador roba 2 cartas; después de la 2, roba 1",
                        // Bajo clima no se duplica nada (HabilidadService.calcularFila): Claude lo dudó jugando
                        "ningún otro efecto la mejora", "ni un líder que duplica esa fila");
    }

    @Test
    @DisplayName("jugar_partida: estilo por defecto, estilos conocidos y los pasos clave")
    void jugarPartida() {
        Prompts prompts = new Prompts();

        assertThat(prompts.textoJugarPartida(null)).contains("Estilo equilibrado").contains("esperar_turno").contains("Qué podés hacer");
        assertThat(prompts.textoJugarPartida(" Agresivo ")).contains("Estilo agresivo");
        assertThat(prompts.textoJugarPartida("conservador")).contains("Estilo conservador").contains("No abandones");
    }

    @Test
    @DisplayName("los prompts llegan como mensaje del usuario (no del asistente)")
    void rolUsuario() {
        var r = new Prompts().jugarPartida(null);

        assertThat(r.messages()).singleElement().satisfies(m -> {
            assertThat(m.role()).isEqualTo(io.modelcontextprotocol.spec.McpSchema.Role.USER);
            assertThat(((io.modelcontextprotocol.spec.McpSchema.TextContent) m.content()).text()).contains("Estilo equilibrado");
        });
    }

    @Test
    @DisplayName("armar_mazo menciona la facción y el mínimo de 22 unidades")
    void armarMazo() {
        assertThat(new Prompts().textoArmarMazo("MONSTRUOS")).contains("facción MONSTRUOS").contains("22 unidades");
    }
}
