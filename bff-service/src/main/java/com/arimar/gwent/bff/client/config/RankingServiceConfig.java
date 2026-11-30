package com.arimar.gwent.bff.client.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Getter
@Setter
@Configuration
@ConfigurationProperties("gwent.services.ranking")
public class RankingServiceConfig {
    private String name;
    private String baseUrl;
    private String leaderboardUrl;
    private String myRankUrl;
}
