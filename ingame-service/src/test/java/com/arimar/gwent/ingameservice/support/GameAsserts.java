package com.arimar.gwent.ingameservice.support;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Aserciones comunes de los tests de partidas. */
public final class GameAsserts {

    private GameAsserts() {
    }

    /** Comprueba que {@code call} lanza un {@link ResponseStatusException} con ese status y motivo. */
    public static void assertStatus(ThrowingCallable call, HttpStatus status, String fragmentoMotivo) {
        assertThatThrownBy(call)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException rse = (ResponseStatusException) e;
                    assertThat(rse.getStatusCode()).isEqualTo(status);
                    assertThat(rse.getReason()).contains(fragmentoMotivo);
                });
    }
}
