package com.arimar.gwent.bff.controller;

import com.arimar.gwent.bff.client.AuthServiceClient;
import com.arimar.gwent.bff.client.JugadorServiceClient;
import com.arimar.gwent.bff.config.SecurityConfig;
import com.arimar.gwent.bff.security.ActorResolver;
import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.contracts.auth.response.TokenResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Registro y login del BFF (DT-06: el login respondía 202 con status 201 en el body). */
@WebMvcTest(AuthControllerImpl.class)
@Import(SecurityConfig.class)
@ImportAutoConfiguration(RestClientAutoConfiguration.class)
@DisplayName("AuthControllerImpl (BFF)")
class AuthControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean private AuthServiceClient authClient;
    @MockitoBean private JugadorServiceClient jugadorClient;
    @MockitoBean private ActorResolver actorResolver;
    @MockitoBean private JwtDecoder jwtDecoder;

    private static GenericResponseDTO<TokenResponse> token() {
        TokenResponse t = new TokenResponse();
        t.setAccessToken("jwt-de-prueba");
        t.setExpiresIn(3600L);
        return GenericResponseDTO.<TokenResponse>builder().data(t).build();
    }

    @Test
    @DisplayName("Login correcto → 200 en el header y en el body (antes 202 / 201)")
    void login200() throws Exception {
        when(authClient.login(any())).thenReturn(token());

        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"geralt\",\"password\":\"secreto123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.accessToken").value("jwt-de-prueba"));
    }

    @Test
    @DisplayName("Login sin identifier → 400 y no llama a auth-service")
    void loginInvalido() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"secreto123\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authClient);
    }

    @Test
    @DisplayName("Registro correcto → 201 en el header y en el body, y crea el perfil con el token emitido")
    void registro201() throws Exception {
        when(authClient.register(any())).thenReturn(token());

        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"geralt","password":"secreto123","email":"g@rivia.com",
                                 "gameId":"lobo_blanco","tag":"1234"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201));

        verify(jugadorClient).createProfile(eq("geralt"), eq("jwt-de-prueba"));
    }
}
