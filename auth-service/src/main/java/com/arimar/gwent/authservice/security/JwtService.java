package com.arimar.gwent.authservice.security;

import com.arimar.gwent.authservice.config.security.JWTConfigurationProperties;
import com.arimar.gwent.contracts.auth.claims.JwtClaimNames;
import com.arimar.gwent.domain.user.UserEntity;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class JwtService {

    private final JwtEncoder encoder;
    private final JWTConfigurationProperties props;
    private final JWKSet jwkSet;
    private final String keyId;

    public JwtService(ResourceLoader loader, JWTConfigurationProperties props) {
        this.props = props;

        // 1) leer claves PEM (fuera del repositorio; la primera vez se generan si se permite)
        prepararClaves(props);
        RSAPrivateKey privateKey = PemKeys.readPrivateKey(loader, props.privateKeyPem());
        RSAPublicKey  publicKey  = PemKeys.readPublicKey(loader, props.publicKeyPem());

        // 2) armar JWK (Nimbus)
        RSAKey rsaKey = new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(huella(publicKey)) // kid = huella de la clave: al rotarla, los demás servicios ven un kid nuevo y releen el JWKS
                .keyUse(com.nimbusds.jose.jwk.KeyUse.SIGNATURE) // "use": "sig"
                .algorithm(com.nimbusds.jose.JWSAlgorithm.RS256) // "alg": "RS256"
                .build();

        JWKSet jwkSet = new JWKSet(rsaKey);

        // 3) encoder RS256
        var jwkSource = new ImmutableJWKSet<SecurityContext>(jwkSet);
        this.encoder = new NimbusJwtEncoder(jwkSource);
        this.jwkSet = jwkSet;
        this.keyId = rsaKey.getKeyID();
        log.info("Clave de firma JWT cargada (kid {})", keyId);
    }

    /** Huella RFC 7638 de la clave pública. */
    private static String huella(RSAPublicKey publicKey) {
        try {
            return new RSAKey.Builder(publicKey).build().computeThumbprint().toString();
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new IllegalStateException("No se pudo calcular la huella de la clave JWT", e);
        }
    }

    private static void prepararClaves(JWTConfigurationProperties props) {
        Path privada = PemKeys.filePath(props.privateKeyPem());
        Path publica = PemKeys.filePath(props.publicKeyPem());
        if (!props.generateIfMissing() || privada == null || publica == null) return;
        boolean hayPrivada = Files.exists(privada);
        boolean hayPublica = Files.exists(publica);
        if (hayPrivada && hayPublica) return;
        if (hayPrivada || hayPublica) {
            throw new IllegalStateException("Falta una de las dos claves JWT (" + (hayPrivada ? publica : privada)
                    + "). Borrá la otra para generar un par nuevo o restaurá la que falta.");
        }
        PemKeys.generate(privada, publica);
        log.warn("No había claves JWT: se generó un par nuevo en {}. Los tokens emitidos antes dejan de ser válidos.",
                privada.getParent());
    }

    public TokenIssued issueToken(UserEntity user) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(props.ttlSeconds());

        String userId = user.getUserId().toString();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.issuer())
                .audience(List.of(props.audience()))
                .issuedAt(now)
                .expiresAt(exp)
                .subject(userId)               // sub = playerId
                .id(UUID.randomUUID().toString())// jti
                // domain claims (los tuyos)
                .claim(JwtClaimNames.USER_ID, userId)
                .claim(JwtClaimNames.USERNAME, user.getUsername())
                .claim(JwtClaimNames.GAME_ID, user.getGameId())
                .claim(JwtClaimNames.TAG, user.getTag())
                .build();

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                .keyId(keyId)
                .build();

        String token = encoder.encode(JwtEncoderParameters.from(header, claims))
                .getTokenValue();

        return new TokenIssued(token, props.ttlSeconds());
    }

    public Map<String, Object> publicJwks() {
        return jwkSet.toPublicJWKSet().toJSONObject();
    }


    public record TokenIssued(String token, long expiresInSeconds) {}
}
