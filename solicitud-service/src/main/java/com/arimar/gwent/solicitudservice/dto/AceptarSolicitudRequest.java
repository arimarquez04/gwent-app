package com.arimar.gwent.solicitudservice.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AceptarSolicitudRequest {

    @NotNull
    private Long mazoId;
}
