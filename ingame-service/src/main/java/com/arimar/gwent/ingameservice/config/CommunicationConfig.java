package com.arimar.gwent.ingameservice.config;

import com.arimar.gwent.communication.config.CommonsCommunicationAutoConfig;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Configuration;

/**
 * Registra GenericRestInvoker y RemoteServiceErrorMapper de gwent-communication (los usa JugadorServiceClient).
 * El AutoConfiguration.imports de gwent-communication no está en META-INF/spring/, así que Spring no lo descubre solo.
 * Va en una @Configuration aparte, y no en la clase principal, para que los tests de slice (@WebMvcTest, @DataJpaTest)
 * no la carguen: en esos contextos no hay RestClient.Builder.
 */
@Configuration
@ImportAutoConfiguration(CommonsCommunicationAutoConfig.class)
public class CommunicationConfig {
}
