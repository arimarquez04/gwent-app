package com.arimar.gwent.bff.client;

import com.arimar.gwent.bff.client.config.IngameServiceConfig;
import com.arimar.gwent.bff.dto.ingame.JugarCartaRequest;
import com.arimar.gwent.bff.dto.ingame.MulliganRequest;
import com.arimar.gwent.bff.dto.ingame.PartidaDTO;
import com.arimar.gwent.bff.dto.ingame.UsarLiderRequest;
import com.arimar.gwent.common.exception.ErrorDTO;
import com.arimar.gwent.common.exception.InternalService4xxErrorException;
import com.arimar.gwent.common.exception.InternalService5xxErrorException;
import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.communication.error.RemoteServiceErrorMapperImpl;
import com.arimar.gwent.communication.invoker.GenericRestInvoker;
import com.arimar.gwent.communication.invoker.ServiceCallResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.*;

/**
 * Plan de tests de partidas, §5.8 (BF-01 a BF-04): métodos de partida de {@link IngameServiceClient}.
 * El invoker está mockeado; el mapper de errores es el real de gwent-commons.
 */
@DisplayName("IngameServiceClient — partidas (BFF)")
class IngameServiceClientPartidaTest {

    private static final String BASE = "http://localhost:8083/ingame/v1/partidas";

    private final GenericRestInvoker invoker = mock(GenericRestInvoker.class);
    private final IngameServiceClient client;

    private static final MulliganRequest MULLIGAN = new MulliganRequest();
    private static final JugarCartaRequest JUGAR = new JugarCartaRequest();
    private static final UsarLiderRequest LIDER = new UsarLiderRequest();

    IngameServiceClientPartidaTest() {
        IngameServiceConfig cfg = new IngameServiceConfig();
        cfg.setName("ingame-service");
        cfg.setBaseUrl("http://localhost:8083");
        cfg.setPartidasUrl("/ingame/v1/partidas");
        client = new IngameServiceClient(cfg, invoker, new RemoteServiceErrorMapperImpl());
    }

    /** Operación, método HTTP, URL esperada y body esperado. */
    static Stream<Arguments> operaciones() {
        return Stream.of(
                arguments("getPartidaActiva", HttpMethod.GET, BASE + "/activa", null,
                        (Function<IngameServiceClient, ?>) IngameServiceClient::getPartidaActiva),
                arguments("getPartida", HttpMethod.GET, BASE + "/7", null,
                        (Function<IngameServiceClient, ?>) c -> c.getPartida(7L)),
                arguments("mulligan", HttpMethod.POST, BASE + "/7/mulligan", MULLIGAN,
                        (Function<IngameServiceClient, ?>) c -> c.mulligan(7L, MULLIGAN)),
                arguments("jugarCarta", HttpMethod.POST, BASE + "/7/jugar-carta", JUGAR,
                        (Function<IngameServiceClient, ?>) c -> c.jugarCarta(7L, JUGAR)),
                arguments("pasar", HttpMethod.POST, BASE + "/7/pasar", null,
                        (Function<IngameServiceClient, ?>) c -> c.pasar(7L)),
                arguments("usarLider", HttpMethod.POST, BASE + "/7/usar-lider", LIDER,
                        (Function<IngameServiceClient, ?>) c -> c.usarLider(7L, LIDER)),
                arguments("abandonar", HttpMethod.POST, BASE + "/7/abandonar", null,
                        (Function<IngameServiceClient, ?>) c -> c.abandonar(7L)));
    }

    private void responde(ServiceCallResponse<PartidaDTO> r) {
        doReturn(r).when(invoker).exchange(any(), anyString(), any(), any(), any());
    }

    @ParameterizedTest(name = "BF-01/02 {0}: {1} {2} y devuelve la respuesta tal cual")
    @MethodSource("operaciones")
    void llamaYDevuelve(String op, HttpMethod metodo, String url, Object body,
                        Function<IngameServiceClient, ?> llamada) {
        GenericResponseDTO<PartidaDTO> ok = GenericResponseDTO.<PartidaDTO>builder().status(200).build();
        responde(new ServiceCallResponse<>(HttpStatus.OK, ok, null));

        Object resultado = llamada.apply(client);

        assertThat(resultado).isSameAs(ok);
        if (body == null) {
            verify(invoker).exchange(eq(metodo), eq(url), isNull(), eq(Map.of()), any());
        } else {
            verify(invoker).exchange(eq(metodo), eq(url), same(body), eq(Map.of()), any());
        }
    }

    @ParameterizedTest(name = "BF-03 {0}: un 409 de ingame lanza InternalService4xxErrorException con el ErrorDTO")
    @MethodSource("operaciones")
    void error4xx(String op, HttpMethod metodo, String url, Object body, Function<IngameServiceClient, ?> llamada) {
        ErrorDTO upstream = ErrorDTO.builder().status(HttpStatus.CONFLICT).message("It is not your turn").build();
        responde(new ServiceCallResponse<>(HttpStatus.CONFLICT, null, upstream));

        assertThatThrownBy(() -> llamada.apply(client))
                .isInstanceOf(InternalService4xxErrorException.class)
                .satisfies(e -> assertThat(((InternalService4xxErrorException) e).getError()).isSameAs(upstream));
    }

    @ParameterizedTest(name = "BF-04 {0}: un error de transporte (503) lanza InternalService5xxErrorException")
    @MethodSource("operaciones")
    void errorTransporte(String op, HttpMethod metodo, String url, Object body, Function<IngameServiceClient, ?> llamada) {
        ErrorDTO transporte = ErrorDTO.builder().status(HttpStatus.SERVICE_UNAVAILABLE).type("TRANSPORT_ERROR").build();
        responde(new ServiceCallResponse<>(HttpStatus.SERVICE_UNAVAILABLE, null, transporte));

        assertThatThrownBy(() -> llamada.apply(client)).isInstanceOf(InternalService5xxErrorException.class);
    }
}
