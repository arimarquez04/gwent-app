package com.arimar.gwent.solicitudservice.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
public class SolicitudDTO {

    private Long id;
    private UUID jugadorCreadorId;
    private UUID jugadorOponenteId;
    private Long mazoCreadorId;
    private Long mazoOponenteId;
    private String estado;
    private Long partidaId;
    private LocalDateTime createdAt;
    private LocalDateTime modifiedAt;
}
