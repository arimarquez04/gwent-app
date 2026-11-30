package com.arimar.gwent.bff.client;

import com.arimar.gwent.bff.client.config.AuthServiceConfig;
import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.communication.error.RemoteServiceErrorMapper;
import com.arimar.gwent.communication.invoker.GenericRestInvoker;
import com.arimar.gwent.communication.invoker.ServiceCallResponse;
import com.arimar.gwent.contracts.auth.request.LoginRequest;
import com.arimar.gwent.contracts.auth.request.RegisterRequest;
import com.arimar.gwent.contracts.auth.response.TokenResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Cliente de auth-service. Todas las llamadas van por {@link GenericRestInvoker}.
 * (DT-07: se quitaron las versiones de register/login con un RestClient propio, que no se usaban.)
 */
@Component
@Slf4j
public class AuthServiceClient {

    private final AuthServiceConfig cfg;
    private final GenericRestInvoker invoker;
    private final RemoteServiceErrorMapper errorMapper;

    public AuthServiceClient(AuthServiceConfig authServiceConfig, GenericRestInvoker invoker,
                             RemoteServiceErrorMapper errorMapper) {
        this.cfg = authServiceConfig;
        this.invoker = invoker;
        this.errorMapper = errorMapper;
    }

    public GenericResponseDTO<TokenResponse> register(RegisterRequest request) {
        String url = cfg.getBaseUrl() + cfg.getV1Version() + cfg.getRegister();
        ServiceCallResponse<TokenResponse> response =
                invoker.exchange(HttpMethod.POST, url, request, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public GenericResponseDTO<TokenResponse> login(LoginRequest request) {
        String url = cfg.getBaseUrl() + cfg.getV1Version() + cfg.getLogin();
        ServiceCallResponse<TokenResponse> response =
                invoker.exchange(HttpMethod.POST, url, request, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }

    public GenericResponseDTO<String> changePassword(String username, String currentPassword, String newPassword) {
        String url = cfg.getBaseUrl() + cfg.getV1Version() + cfg.getChangePasswordUrl();
        Map<String, String> body = Map.of(
                "username", username,
                "currentPassword", currentPassword,
                "newPassword", newPassword
        );
        ServiceCallResponse<String> response =
                invoker.exchange(HttpMethod.PATCH, url, body, Map.of(), new ParameterizedTypeReference<>() {});
        if (response.isOk()) return response.ok();
        throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
    }
}
