package com.arimar.gwent.bff.client.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Getter
@Setter
@Configuration
@ConfigurationProperties("gwent.services.solicitud")
public class SolicitudServiceConfig {

    private String name;
    private String baseUrl;
    private String solicitudesUrl;
    private String recibidasUrl;
    private String enviadasUrl;
}
