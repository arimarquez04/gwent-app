package com.arimar.gwent.authservice.service;

import com.arimar.gwent.authservice.dto.ChangePasswordRequest;
import com.arimar.gwent.authservice.exception.ConflictException;
import com.arimar.gwent.authservice.exception.UnauthorizedException;
import com.arimar.gwent.authservice.repository.UserEntityRepository;
import com.arimar.gwent.authservice.security.JwtService;
import com.arimar.gwent.contracts.auth.request.LoginRequest;
import com.arimar.gwent.contracts.auth.request.RegisterRequest;
import com.arimar.gwent.contracts.auth.response.TokenResponse;
import com.arimar.gwent.domain.user.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    // Nunca se loguean claves ni tokens; los emails van enmascarados (enmascarar()).
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserEntityRepository repo;
    private final PasswordEncoder encoder;
    private final JwtService jwtService;

    public AuthService(UserEntityRepository repo, PasswordEncoder encoder, JwtService jwtService) {
        this.repo = repo;
        this.encoder = encoder;
        this.jwtService = jwtService;
    }

    public TokenResponse register(RegisterRequest req) {
        if (repo.existsByUsername(req.getUsername())){
            log.warn("Registro rechazado: el usuario '{}' ya existe", req.getUsername());
            throw new ConflictException("username already exists");
        }
        if (req.getEmail() != null && repo.existsByEmail(req.getEmail())){
            log.warn("Registro rechazado: el email {} ya está registrado", enmascarar(req.getEmail()));
            throw new ConflictException("email already exists");
        }
        if (repo.existsByGameIdAndTag(req.getGameId(), req.getTag())) {
            log.warn("Registro rechazado: {}#{} ya existe", req.getGameId(), req.getTag());
            throw new ConflictException("gameId#tag already exists");
        }

        UserEntity newUser = UserEntity.builder()
                .username(req.getUsername())
                .email(req.getEmail())
                .gameId(req.getGameId())
                .tag(req.getTag())
                .password(encoder.encode(req.getPassword()))
                .build();

        UserEntity saved = repo.save(newUser);
        log.info("Usuario registrado: '{}' {}#{} (userId {})", saved.getUsername(), saved.getGameId(), saved.getTag(), saved.getUserId());

        JwtService.TokenIssued issued = jwtService.issueToken(saved);
        TokenResponse tokenResponse = new TokenResponse();
        tokenResponse.setAccessToken(issued.token());
        //tokenResponse.setTokenType("Bearer")
        tokenResponse.setExpiresIn(issued.expiresInSeconds());
        return tokenResponse;    }

    public TokenResponse login(LoginRequest req) {
        UserEntity acc = findByIdentifier(req.getIdentifier())
            .orElseThrow(() -> {
                log.warn("Login fallido: no existe ningún usuario con {} {}", tipoIdentificador(req.getIdentifier()), enmascarar(req.getIdentifier()));
                return new UnauthorizedException("invalid credentials");
            });

        if (!encoder.matches(req.getPassword(), acc.getPassword())) {
            log.warn("Login fallido: clave incorrecta para {}#{}", acc.getGameId(), acc.getTag());
            throw new UnauthorizedException("invalid credentials");
        }
        log.info("Login correcto: {}#{} (por {})", acc.getGameId(), acc.getTag(), tipoIdentificador(req.getIdentifier()));

        JwtService.TokenIssued issued = jwtService.issueToken(acc);
        TokenResponse tokenResponse = new TokenResponse();
        tokenResponse.setAccessToken(issued.token());
        //tokenResponse.setTokenType("Bearer")
        tokenResponse.setExpiresIn(issued.expiresInSeconds());
        return tokenResponse;
    }

    public void changePassword(ChangePasswordRequest req) {
        UserEntity user = repo.findByUsername(req.getUsername())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (!encoder.matches(req.getCurrentPassword(), user.getPassword())) {
            log.warn("Cambio de clave rechazado: la clave actual no coincide ({}#{})", user.getGameId(), user.getTag());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Current password is incorrect");
        }
        user.setPassword(encoder.encode(req.getNewPassword()));
        repo.save(user);
        log.info("Clave cambiada: {}#{}", user.getGameId(), user.getTag());
    }

    /** Con qué se identificó el jugador al hacer login (mismo criterio que findByIdentifier). */
    static String tipoIdentificador(String identifier) {
        if (identifier == null) return "identificador vacío";
        if (identifier.contains("@")) return "email";
        if (identifier.contains("#")) return "gameId#tag";
        return "usuario";
    }

    /** "ariel@gmail.com" → "ar***@gmail.com"; lo que no es un email se deja como está. */
    static String enmascarar(String identifier) {
        if (identifier == null) return null;
        int arroba = identifier.indexOf('@');
        if (arroba < 0) return identifier;
        return identifier.substring(0, Math.min(2, arroba)) + "***" + identifier.substring(arroba);
    }

    private java.util.Optional<UserEntity> findByIdentifier(String identifier) {
        if (identifier == null) return java.util.Optional.empty();

        if (identifier.contains("@")) {
            return repo.findByEmail(identifier);
        }
        if (identifier.contains("#")) {
            String[] parts = identifier.split("#", 2);
            if (parts.length != 2) return java.util.Optional.empty();
            return repo.findByGameIdAndTag(parts[0], parts[1]);
        }
        return repo.findByUsername(identifier);
    }

}
