package com.arimar.gwent.bff.client;

import com.arimar.gwent.bff.client.config.IngameServiceConfig;
import com.arimar.gwent.common.exception.ErrorDTO;
import com.arimar.gwent.common.exception.InternalService4xxErrorException;
import com.arimar.gwent.common.exception.InternalService5xxErrorException;
import com.arimar.gwent.communication.error.RemoteServiceErrorMapperImpl;
import com.arimar.gwent.communication.invoker.GenericRestInvoker;
import com.arimar.gwent.communication.invoker.ServiceCallResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * {@link IngameServiceClient#deleteMazo(Long)}: ingame-service responde 204 sin body al borrar.
 * El invoker está mockeado; el mapper de errores es el real de gwent-commons (DT-18).
 */
@DisplayName("IngameServiceClient — deleteMazo (BFF)")
class IngameServiceClientMazoTest {

    private static final String URL = "http://localhost:8083/ingame/v1/players/me/mazos/9";

    private final GenericRestInvoker invoker = mock(GenericRestInvoker.class);
    private final IngameServiceClient client;

    IngameServiceClientMazoTest() {
        IngameServiceConfig cfg = new IngameServiceConfig();
        cfg.setName("ingame-service");
        cfg.setBaseUrl("http://localhost:8083");
        cfg.setMazosUrl("/ingame/v1/players/me/mazos");
        client = new IngameServiceClient(cfg, invoker, new RemoteServiceErrorMapperImpl());
    }

    private void responde(ServiceCallResponse<Void> r) {
        doReturn(r).when(invoker).exchange(any(), anyString(), any(), any(), any());
    }

    // GenericRestInvokerImpl arma ServiceCallResponse(204, null, null) para un 204; isOk() da false.
    @Test
    @DisplayName("Un 204 de ingame (mazo borrado) no es error")
    void noContentNoEsError() {
        responde(new ServiceCallResponse<>(HttpStatus.NO_CONTENT, null, null));

        assertThatCode(() -> client.deleteMazo(9L)).doesNotThrowAnyException();
        verify(invoker).exchange(eq(HttpMethod.DELETE), eq(URL), isNull(), eq(Map.of()), any());
    }

    @Test
    @DisplayName("Un 404 (mazo inexistente o ajeno) lanza InternalService4xxErrorException")
    void noEncontrado() {
        responde(new ServiceCallResponse<>(HttpStatus.NOT_FOUND, null,
                ErrorDTO.builder().status(HttpStatus.NOT_FOUND).message("Deck not found").build()));

        assertThatThrownBy(() -> client.deleteMazo(9L)).isInstanceOf(InternalService4xxErrorException.class);
    }

    @Test
    @DisplayName("Un 409 (mazo usado en una partida, DT-16) lanza InternalService4xxErrorException")
    void usadoEnPartida() {
        responde(new ServiceCallResponse<>(HttpStatus.CONFLICT, null,
                ErrorDTO.builder().status(HttpStatus.CONFLICT).message("Data integrity violation").build()));

        assertThatThrownBy(() -> client.deleteMazo(9L)).isInstanceOf(InternalService4xxErrorException.class);
    }

    @Test
    @DisplayName("Un error de transporte (503) lanza InternalService5xxErrorException")
    void transporte() {
        responde(new ServiceCallResponse<>(HttpStatus.SERVICE_UNAVAILABLE, null,
                ErrorDTO.builder().status(HttpStatus.SERVICE_UNAVAILABLE).type("TRANSPORT_ERROR").build()));

        assertThatThrownBy(() -> client.deleteMazo(9L)).isInstanceOf(InternalService5xxErrorException.class);
    }

    @Test
    @DisplayName("Un 2xx sin ok pero con ErrorDTO sigue siendo error")
    void dosXXConError() {
        responde(new ServiceCallResponse<>(HttpStatus.NO_CONTENT, null,
                ErrorDTO.builder().status(HttpStatus.NO_CONTENT).message("raro").build()));

        assertThatThrownBy(() -> client.deleteMazo(9L)).isInstanceOf(RuntimeException.class);
    }
}
