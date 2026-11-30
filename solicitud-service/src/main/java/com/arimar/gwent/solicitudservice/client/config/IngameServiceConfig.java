package com.arimar.gwent.solicitudservice.client.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Getter
@Setter
@Configuration
@ConfigurationProperties("gwent.services.ingame")
public class IngameServiceConfig {

    private String name;
    private String baseUrl;
    private String mazosUrl;
    private String partidasUrl;
}
