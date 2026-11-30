package com.arimar.gwent.bff.controller;

import com.arimar.gwent.bff.client.AuthServiceClient;
import com.arimar.gwent.bff.client.JugadorServiceClient;
import com.arimar.gwent.bff.dto.auth.ChangePasswordRequest;
import com.arimar.gwent.bff.security.ActorResolver;
import com.arimar.gwent.common.response.GenericResponseDTO;
import com.arimar.gwent.common.utils.exception.BadRequestException;
import com.arimar.gwent.contracts.auth.request.LoginRequest;
import com.arimar.gwent.contracts.auth.request.RegisterRequest;
import com.arimar.gwent.contracts.auth.response.TokenResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${gwent.services.bff.v1-version}")
public class AuthControllerImpl implements AuthController {

    private final AuthServiceClient authServiceClient;
    private final JugadorServiceClient jugadorServiceClient;
    private final ActorResolver actorResolver;
    @Value("${spring.application.name}")
    private String serviceOrigin;

    public AuthControllerImpl(AuthServiceClient authServiceClient, JugadorServiceClient jugadorServiceClient,
                               ActorResolver actorResolver) {
        this.authServiceClient = authServiceClient;
        this.jugadorServiceClient = jugadorServiceClient;
        this.actorResolver = actorResolver;
    }

    @Override
    @ResponseStatus(HttpStatus.CREATED)
    public GenericResponseDTO<TokenResponse> register(@Valid @RequestBody RegisterRequest req,
                                                      BindingResult bindingResult) throws BadRequestException {

        if (bindingResult.hasErrors()) {
            throw new BadRequestException(bindingResult);
        }
        TokenResponse tokenData = authServiceClient.register(req).getData();
        jugadorServiceClient.createProfile(req.getUsername(), tokenData.getAccessToken());
        return GenericResponseDTO.<TokenResponse>builder()
                .data(tokenData)
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.CREATED.value())
                .build();
    }

    @Override
    @ResponseStatus(HttpStatus.OK)
    public GenericResponseDTO<TokenResponse> login(LoginRequest req, BindingResult bindingResult) throws BadRequestException {
        if (bindingResult.hasErrors()) {
            throw new BadRequestException(bindingResult);
        }
        // 200 en el header y en el body: antes respondía 202 con status 201 en el body (DT-06)
        return GenericResponseDTO.<TokenResponse>builder()
                .data(authServiceClient.login(req).getData())
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.OK.value())
                .build();
    }

    @Override
    public GenericResponseDTO<String> changePassword(@Valid @RequestBody ChangePasswordRequest req,
                                                     BindingResult bindingResult) throws BadRequestException {
        if (bindingResult.hasErrors()) {
            throw new BadRequestException(bindingResult);
        }
        String username = actorResolver.currentActor().getUsername();
        return authServiceClient.changePassword(username, req.getCurrentPassword(), req.getNewPassword());
    }
}

