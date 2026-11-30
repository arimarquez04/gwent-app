package com.arimar.gwent.solicitudservice.client.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.UUID;

@Data
@AllArgsConstructor
public class CreatePartidaRequest {

    private UUID oponenteId;
    private Long mazoId;
    private Long mazoOponenteId;
}
