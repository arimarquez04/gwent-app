package com.arimar.gwent.bff.controller;

import com.arimar.gwent.bff.client.IngameServiceClient;
import com.arimar.gwent.bff.config.SecurityConfig;
import com.arimar.gwent.bff.dto.ingame.PartidaDTO;
import com.arimar.gwent.common.exception.ErrorDTO;
import com.arimar.gwent.common.exception.InternalService4xxErrorException;
import com.arimar.gwent.common.exception.InternalService5xxErrorException;
import com.arimar.gwent.common.response.GenericResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Plan de tests de partidas, §5.8 (BF-05 a BF-08): {@link PartidaGatewayController} con la seguridad y el
 * {@code GlobalExceptionHandler} reales del BFF. {@link IngameServiceClient} está mockeado.
 */
@WebMvcTest(PartidaGatewayController.class)
@Import(SecurityConfig.class)
// GwentMsApplication importa CommonsCommunicationAutoConfig, que también aplica al slice y necesita un RestClient.Builder.
@ImportAutoConfiguration(RestClientAutoConfiguration.class)
@DisplayName("PartidaGatewayController (BFF)")
class PartidaGatewayControllerTest {

    private static final String BASE = "/api/v1/partidas";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private IngameServiceClient client;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static GenericResponseDTO<PartidaDTO> ok() {
        PartidaDTO dto = new PartidaDTO();
        dto.setId(7L);
        dto.setEstado("EN_CURSO");
        return GenericResponseDTO.<PartidaDTO>builder().serviceOrigin("ingame-service").status(200).data(dto).build();
    }

    @Test
    @DisplayName("BF-09 GET /activa delega en getPartidaActiva")
    void partidaActiva() throws Exception {
        when(client.getPartidaActiva()).thenReturn(ok());

        mvc.perform(get(BASE + "/activa").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(7));

        verify(client).getPartidaActiva();
        verify(client, never()).getPartida(any());
    }

    @Test
    @DisplayName("BF-05 GET /{id} delega en el cliente y devuelve la respuesta de ingame")
    void getPartida() throws Exception {
        when(client.getPartida(7L)).thenReturn(ok());

        mvc.perform(get(BASE + "/7").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceOrigin").value("ingame-service"))
                .andExpect(jsonPath("$.data.estado").value("EN_CURSO"));
    }

    @Test
    @DisplayName("BF-05 POST /{id}/mulligan, /jugar-carta, /pasar y /usar-lider delegan con id y body")
    void accionesDelegan() throws Exception {
        when(client.mulligan(any(), any())).thenReturn(ok());
        when(client.jugarCarta(any(), any())).thenReturn(ok());
        when(client.pasar(any())).thenReturn(ok());
        when(client.usarLider(any(), any())).thenReturn(ok());
        when(client.abandonar(any())).thenReturn(ok());

        mvc.perform(post(BASE + "/7/mulligan").with(jwt()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"cartaPartidaIds\":[1,2]}")).andExpect(status().isOk());
        mvc.perform(post(BASE + "/7/jugar-carta").with(jwt()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"cartaPartidaId\":42,\"fila\":\"ASEDIO\"}")).andExpect(status().isOk());
        mvc.perform(post(BASE + "/7/pasar").with(jwt())).andExpect(status().isOk());
        mvc.perform(post(BASE + "/7/usar-lider").with(jwt())).andExpect(status().isOk());
        mvc.perform(post(BASE + "/7/abandonar").with(jwt())).andExpect(status().isOk());

        verify(client).mulligan(eq(7L), argThat(r -> r.getCartaPartidaIds().size() == 2));
        verify(client).jugarCarta(eq(7L), argThat(r -> r.getCartaPartidaId() == 42L && "ASEDIO".equals(r.getFila())));
        verify(client).pasar(7L);
        verify(client).usarLider(7L, null);
        verify(client).abandonar(7L);
    }

    // Regresión DT-19: antes fallaba (ver docs/deuda-tecnica.md#dt-19).
    @Test
    @DisplayName("BF-06 POST /api/v1/partidas (creación directa) → 404, no está expuesta")
    void creacionNoExpuesta() throws Exception {
        mvc.perform(post(BASE).with(jwt()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());

        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("BF-06b POST /api/v1/partidas no llega nunca al cliente (comportamiento actual: 4xx o 5xx)")
    void creacionNoLlegaAlCliente() throws Exception {
        mvc.perform(post(BASE).with(jwt()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(result -> org.assertj.core.api.Assertions
                        .assertThat(result.getResponse().getStatus()).isGreaterThanOrEqualTo(400));

        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("BF-07 un 409 de ingame se propaga con su status y su ErrorDTO")
    void propaga4xx() throws Exception {
        ErrorDTO upstream = ErrorDTO.builder().serviceOrigin("ingame-service")
                .status(HttpStatus.CONFLICT).message("It is not your turn").build();
        when(client.pasar(7L)).thenThrow(new InternalService4xxErrorException("ingame-service", HttpStatus.CONFLICT, upstream));

        mvc.perform(post(BASE + "/7/pasar").with(jwt()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.serviceOrigin").value("ingame-service"))
                .andExpect(jsonPath("$.message").value("It is not your turn"));
    }

    @Test
    @DisplayName("BF-07b un 5xx de ingame se responde como 502")
    void propaga5xx() throws Exception {
        when(client.pasar(7L)).thenThrow(new InternalService5xxErrorException("ingame-service",
                HttpStatus.INTERNAL_SERVER_ERROR, null));

        mvc.perform(post(BASE + "/7/pasar").with(jwt()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Error en servicio interno: ingame-service"));
    }

    @Test
    @DisplayName("BF-08 sin JWT → 401 y el cliente no se llama")
    void sinJwt() throws Exception {
        mvc.perform(get(BASE + "/7"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(client);
    }
}
