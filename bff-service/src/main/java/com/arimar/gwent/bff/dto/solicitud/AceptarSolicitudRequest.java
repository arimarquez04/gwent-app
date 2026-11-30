package com.arimar.gwent.bff.dto.solicitud;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AceptarSolicitudRequest {

    @NotNull
    private Long mazoId;
}
