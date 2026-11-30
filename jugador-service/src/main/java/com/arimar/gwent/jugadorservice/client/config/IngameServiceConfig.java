package com.arimar.gwent.jugadorservice.client.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties("gwent.services.ingame")
public class IngameServiceConfig {
    private String name;
    private String baseUrl;
    /** Con el placeholder {id}. */
    private String resultadoUrl;
}
