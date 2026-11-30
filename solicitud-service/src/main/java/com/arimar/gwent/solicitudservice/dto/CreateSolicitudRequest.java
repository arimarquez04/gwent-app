package com.arimar.gwent.solicitudservice.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
public class CreateSolicitudRequest {

    @NotNull
    private UUID oponenteId;

    @NotNull
    private Long mazoId;
}
