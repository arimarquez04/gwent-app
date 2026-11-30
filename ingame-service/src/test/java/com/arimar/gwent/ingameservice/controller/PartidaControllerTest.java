package com.arimar.gwent.ingameservice.controller;

import com.arimar.gwent.ingameservice.config.security.ActorResolver;
import com.arimar.gwent.ingameservice.config.security.SecurityConfig;
import com.arimar.gwent.ingameservice.domain.enums.EstadoPartida;
import com.arimar.gwent.ingameservice.dto.*;
import com.arimar.gwent.ingameservice.service.PartidaService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static com.arimar.gwent.ingameservice.support.PartidaFixtures.J1;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.J2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Plan de tests de partidas, §5.6 (PC-01 a PC-14).
 *
 * <p>Se usa el {@link ActorResolver} real: el JWT de prueba lleva el claim {@code userId}, así que el test
 * comprueba que la identidad sale del token y no del body. {@link PartidaService} está mockeado.
 */
@WebMvcTest(PartidaController.class)
@Import({SecurityConfig.class, ActorResolver.class})
@DisplayName("PartidaController (+ GlobalExceptionHandler y seguridad)")
class PartidaControllerTest {

    private static final String BASE = "/ingame/v1/partidas";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PartidaService service;

    @MockitoBean
    private JwtDecoder jwtDecoder; // lo exige oauth2ResourceServer(); jwt() no lo usa

    private static JwtRequestPostProcessor como(UUID userId) {
        return jwt().jwt(j -> j.claim("userId", userId.toString()).claim("username", "tester"));
    }

    private static PartidaDTO dto() {
        return PartidaDTO.builder().id(5L).estado(EstadoPartida.EN_CURSO).build();
    }

    @Nested
    @DisplayName("Rutas y respuesta")
    class Rutas {

        @Test
        @DisplayName("PC-01 POST /partidas válido → 201 con GenericResponseDTO; el actor sale del JWT")
        void crear() throws Exception {
            when(service.createPartida(any(), any())).thenReturn(dto());

            mvc.perform(post(BASE).with(como(J1)).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"oponenteId":"%s","mazoId":1,"mazoOponenteId":2}""".formatted(J2)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value(201))
                    .andExpect(jsonPath("$.serviceOrigin").value("ingame-service"))
                    .andExpect(jsonPath("$.data.id").value(5));

            verify(service).createPartida(eq(J1), argThat(r ->
                    r.getOponenteId().equals(J2) && r.getMazoId() == 1L && r.getMazoOponenteId() == 2L));
        }

        @Test
        @DisplayName("PC-20 GET /partidas/activa va a getPartidaActiva, no a /{id}")
        void activa() throws Exception {
            when(service.getPartidaActiva(J1)).thenReturn(dto());

            mvc.perform(get(BASE + "/activa").with(como(J1)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(5));

            verify(service).getPartidaActiva(J1);
            verify(service, never()).getPartida(any(), any());
        }

        @Test
        @DisplayName("PC-03 GET /partidas/{id} → 200")
        void consultar() throws Exception {
            when(service.getPartida(J1, 5L)).thenReturn(dto());

            mvc.perform(get(BASE + "/5").with(como(J1)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(200))
                    .andExpect(jsonPath("$.data.estado").value("EN_CURSO"));
        }

        @Test
        @DisplayName("PC-05 POST /mulligan con {} → 200 y el servicio recibe una lista vacía")
        void mulliganVacio() throws Exception {
            when(service.mulligan(any(), any(), any())).thenReturn(dto());

            mvc.perform(post(BASE + "/5/mulligan").with(como(J1)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk());

            verify(service).mulligan(eq(J1), eq(5L), argThat(r -> r.getCartaPartidaIds().isEmpty()));
        }

        @Test
        @DisplayName("POST /jugar-carta válido → 200 con los campos del body")
        void jugarCarta() throws Exception {
            when(service.jugarCarta(any(), any(), any())).thenReturn(dto());

            mvc.perform(post(BASE + "/5/jugar-carta").with(como(J1)).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"cartaPartidaId":42,"fila":"DISTANCIA","targetCartaId":7}"""))
                    .andExpect(status().isOk());

            verify(service).jugarCarta(eq(J1), eq(5L), argThat(r ->
                    r.getCartaPartidaId() == 42L && r.getTargetCartaId() == 7L && r.getFila().name().equals("DISTANCIA")));
        }

        @Test
        @DisplayName("PC-08 POST /pasar sin body → 200")
        void pasar() throws Exception {
            when(service.pasar(J1, 5L)).thenReturn(dto());

            mvc.perform(post(BASE + "/5/pasar").with(como(J1)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("PC-19 GET /{id}/resultado → 200; el actor sale del JWT (DT-13)")
        void resultado() throws Exception {
            when(service.getResultado(J1, 5L)).thenReturn(ResultadoPartidaDTO.builder().partidaId(5L)
                    .estado(EstadoPartida.TERMINADA).ganadorId(J1).build());

            mvc.perform(get(BASE + "/5/resultado").with(como(J1)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.estado").value("TERMINADA"))
                    .andExpect(jsonPath("$.data.ganadorId").value(J1.toString()));
        }

        @Test
        @DisplayName("PC-18 POST /abandonar sin body → 200; el actor sale del JWT (DT-12)")
        void abandonar() throws Exception {
            when(service.abandonar(J1, 5L)).thenReturn(dto());

            mvc.perform(post(BASE + "/5/abandonar").with(como(J1)))
                    .andExpect(status().isOk());

            verify(service).abandonar(J1, 5L);
        }

        @Test
        @DisplayName("PC-09 POST /usar-lider sin body → 200 y el servicio recibe null")
        void usarLiderSinBody() throws Exception {
            when(service.usarLider(any(), any(), any())).thenReturn(dto());

            mvc.perform(post(BASE + "/5/usar-lider").with(como(J1)))
                    .andExpect(status().isOk());

            verify(service).usarLider(J1, 5L, null);
        }

        @Test
        @DisplayName("POST /usar-lider con body → el servicio lo recibe")
        void usarLiderConBody() throws Exception {
            when(service.usarLider(any(), any(), any())).thenReturn(dto());

            mvc.perform(post(BASE + "/5/usar-lider").with(como(J1)).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"descartarIds":[1,2]}"""))
                    .andExpect(status().isOk());

            verify(service).usarLider(eq(J1), eq(5L), argThat(r -> r.getDescartarIds().size() == 2));
        }
    }

    @Nested
    @DisplayName("Identidad y seguridad")
    class Seguridad {

        @Test
        @DisplayName("PC-13 sin JWT → 401 y el servicio no se llama")
        void sinJwt() throws Exception {
            mvc.perform(get(BASE + "/5"))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(service);
        }

        @Test
        @DisplayName("PC-14 un 'jugadorId' en el body no cambia el actor: se usa el del JWT")
        void ignoraIdentidadDelBody() throws Exception {
            when(service.createPartida(any(), any())).thenReturn(dto());

            mvc.perform(post(BASE).with(como(J2)).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"jugadorId":"%s","oponenteId":"%s","mazoId":1,"mazoOponenteId":2}"""
                                    .formatted(J1, J1)))
                    .andExpect(status().isCreated());

            verify(service).createPartida(eq(J2), any());
        }

        // Documenta el comportamiento actual: un JWT válido sin claim userId hace fallar a ActorResolver
        // (UUID.fromString(null)) y cae en el handler genérico. auth-service siempre emite el claim.
        @Test
        @DisplayName("PC-15 JWT sin claim userId → 500 (comportamiento actual)")
        void jwtSinUserId() throws Exception {
            mvc.perform(get(BASE + "/5").with(jwt()))
                    .andExpect(status().isInternalServerError());

            verifyNoInteractions(service);
        }
    }

    @Nested
    @DisplayName("Errores (GlobalExceptionHandler)")
    class Errores {

        @Test
        @DisplayName("PC-04 id no numérico → 400 con el nombre del parámetro")
        void idNoNumerico() throws Exception {
            mvc.perform(get(BASE + "/abc").with(como(J1)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("'id'")));
        }

        @Test
        @DisplayName("PC-10 ResponseStatusException 409 → 409 con ErrorDTO y el motivo como mensaje")
        void responseStatus() throws Exception {
            when(service.pasar(J1, 5L)).thenThrow(new ResponseStatusException(CONFLICT, "It is not your turn"));

            mvc.perform(post(BASE + "/5/pasar").with(como(J1)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.serviceOrigin").value("ingame-service"))
                    .andExpect(jsonPath("$.message").value("It is not your turn"));
        }

        @Test
        @DisplayName("PC-11 IllegalStateException (transición inválida) → 500 genérico, sin filtrar el detalle")
        void illegalState() throws Exception {
            when(service.pasar(J1, 5L)).thenThrow(new IllegalStateException("Transición de carta inválida: MAZO → CAMPO"));

            mvc.perform(post(BASE + "/5/pasar").with(como(J1)))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.message").value("Internal server error"));
        }

        @Test
        @DisplayName("PC-16 ruta inexistente → 404 (antes 500)")
        void rutaInexistente() throws Exception {
            mvc.perform(get("/ingame/v1/no-existe").with(como(J1)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.status").value(404));
        }

        @Test
        @DisplayName("PC-17 método no soportado (DELETE /partidas/{id}) → 405 (antes 500)")
        void metodoNoSoportado() throws Exception {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(BASE + "/5").with(como(J1)))
                    .andExpect(status().isMethodNotAllowed());
        }

        @Test
        @DisplayName("PC-12 DataIntegrityViolationException → 409")
        void dataIntegrity() throws Exception {
            when(service.pasar(J1, 5L)).thenThrow(new DataIntegrityViolationException("fk"));

            mvc.perform(post(BASE + "/5/pasar").with(como(J1)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Data integrity violation"));
        }

        // Regresión DT-19: antes fallaba (ver docs/deuda-tecnica.md#dt-19).
        @Test
        @DisplayName("PC-02 POST /partidas sin campos obligatorios → 400")
        void crearSinCampos() throws Exception {
            mvc.perform(post(BASE).with(como(J1)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(service);
        }

        // Regresión DT-19: antes fallaba (ver docs/deuda-tecnica.md#dt-19).
        @Test
        @DisplayName("PC-06 POST /jugar-carta sin cartaPartidaId → 400")
        void jugarSinCarta() throws Exception {
            mvc.perform(post(BASE + "/5/jugar-carta").with(como(J1)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());
        }

        // Regresión DT-19: antes fallaba (ver docs/deuda-tecnica.md#dt-19).
        @Test
        @DisplayName("PC-07 POST /jugar-carta con fila inválida → 400")
        void filaInvalida() throws Exception {
            mvc.perform(post(BASE + "/5/jugar-carta").with(como(J1)).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"cartaPartidaId":42,"fila":"INVALIDA"}"""))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Valores permitidos")))
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("'fila'")));
        }
    }
}
