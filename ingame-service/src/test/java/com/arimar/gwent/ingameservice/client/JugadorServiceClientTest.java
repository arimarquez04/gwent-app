package com.arimar.gwent.ingameservice.client;

import com.arimar.gwent.common.exception.ErrorDTO;
import com.arimar.gwent.common.exception.InternalService4xxErrorException;
import com.arimar.gwent.common.exception.InternalService5xxErrorException;
import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.communication.error.RemoteServiceErrorMapperImpl;
import com.arimar.gwent.communication.invoker.GenericRestInvoker;
import com.arimar.gwent.communication.invoker.ServiceCallResponse;
import com.arimar.gwent.ingameservice.client.config.JugadorServiceConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static com.arimar.gwent.ingameservice.support.PartidaFixtures.J1;
import static com.arimar.gwent.ingameservice.support.PartidaFixtures.J2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Plan de tests de partidas, §5.7 (JC-01 a JC-04).
 *
 * <p>El invoker se mockea; el {@code RemoteServiceErrorMapper} es el real de gwent-commons, para reproducir
 * exactamente qué excepción recibe {@code PartidaService.notificarResultado()} en producción.
 */
@DisplayName("JugadorServiceClient")
class JugadorServiceClientTest {

    private static final String URL = "http://localhost:8082/api/v1/players/match-result";

    private final GenericRestInvoker invoker = mock(GenericRestInvoker.class);
    private final JugadorServiceClient client;

    JugadorServiceClientTest() {
        JugadorServiceConfig cfg = new JugadorServiceConfig();
        cfg.setName("jugador-service");
        cfg.setBaseUrl("http://localhost:8082");
        cfg.setMatchResultUrl("/api/v1/players/match-result");
        client = new JugadorServiceClient(cfg, invoker, new RemoteServiceErrorMapperImpl());
    }

    private void responde(ServiceCallResponse<Void> respuesta) {
        doReturn(respuesta).when(invoker).exchange(any(), anyString(), any(), any(), any());
    }

    private static ErrorDTO error(HttpStatus status) {
        return ErrorDTO.builder().status(status).message("boom").build();
    }

    @Test
    @DisplayName("JC-01 hace POST a match-result con jugadores, ganador y empate")
    void llamada() {
        responde(new ServiceCallResponse<>(HttpStatus.OK, GenericResponseDTO.<Void>builder().build(), null));

        client.reportMatchResult(42L, J1, J2, J1, false);

        ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
        verify(invoker).exchange(eq(HttpMethod.POST), eq(URL), body.capture(), eq(Map.of()), any());
        assertThat(body.getValue())
                .hasFieldOrPropertyWithValue("partidaId", 42L)
                .hasFieldOrPropertyWithValue("jugadorUnoId", J1)
                .hasFieldOrPropertyWithValue("jugadorDosId", J2)
                .hasFieldOrPropertyWithValue("ganadorId", J1)
                .hasFieldOrPropertyWithValue("empate", false);
    }

    @Test
    @DisplayName("JC-02 una respuesta con ok no nulo no lanza")
    void respuestaOk() {
        responde(new ServiceCallResponse<>(HttpStatus.OK, GenericResponseDTO.<Void>builder().build(), null));

        assertThatCode(() -> client.reportMatchResult(42L, J1, J2, null, true)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("JC-03 un 404 lanza InternalService4xxErrorException")
    void error4xx() {
        responde(new ServiceCallResponse<>(HttpStatus.NOT_FOUND, null, error(HttpStatus.NOT_FOUND)));

        assertThatThrownBy(() -> client.reportMatchResult(42L, J1, J2, J1, false))
                .isInstanceOf(InternalService4xxErrorException.class);
    }

    @Test
    @DisplayName("JC-03b un 503 (error de transporte) lanza InternalService5xxErrorException")
    void error5xx() {
        responde(new ServiceCallResponse<>(HttpStatus.SERVICE_UNAVAILABLE, null, error(HttpStatus.SERVICE_UNAVAILABLE)));

        assertThatThrownBy(() -> client.reportMatchResult(42L, J1, J2, J1, false))
                .isInstanceOf(InternalService5xxErrorException.class);
    }

    // Regresión DT-18: GenericRestInvokerImpl arma ServiceCallResponse(204, null, null) para un 204, isOk() da false
    // y antes el cliente lanzaba aunque la actualización hubiera funcionado (WARN falso en cada partida).
    @Test
    @DisplayName("JC-04 un 204 de jugador-service no se trata como error")
    void noContentNoEsError() {
        responde(new ServiceCallResponse<>(HttpStatus.NO_CONTENT, null, null));

        assertThatCode(() -> client.reportMatchResult(42L, J1, J2, J1, false)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("JC-05 un 2xx sin ok pero con ErrorDTO sigue siendo error")
    void dosXXConErrorEsError() {
        responde(new ServiceCallResponse<>(HttpStatus.NO_CONTENT, null, error(HttpStatus.NO_CONTENT)));

        assertThatThrownBy(() -> client.reportMatchResult(42L, J1, J2, J1, false)).isInstanceOf(RuntimeException.class);
    }
}
