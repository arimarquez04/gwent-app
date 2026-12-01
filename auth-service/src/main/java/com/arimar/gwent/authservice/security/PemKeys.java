package com.arimar.gwent.authservice.security;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Lee (y, si hace falta, genera) el par de claves RSA con el que auth-service firma los JWT.
 *
 * <p>Una ubicación puede ser un recurso de Spring ({@code classpath:...}, {@code file:...}) o una ruta
 * del sistema de archivos sin prefijo. Las claves reales nunca van en el repositorio: por defecto
 * viven en {@code %LOCALAPPDATA%\GwentMS\keys} (ver {@code gwent.jwt.*} en application.yml).
 */
final class PemKeys {

    private static final int KEY_SIZE = 2048;

    private PemKeys() {}

    static RSAPrivateKey readPrivateKey(ResourceLoader loader, String location) {
        try {
            byte[] der = decode(readPem(loader, location), "PRIVATE KEY");
            return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read RSA private key from " + location, e);
        }
    }

    static RSAPublicKey readPublicKey(ResourceLoader loader, String location) {
        try {
            byte[] der = decode(readPem(loader, location), "PUBLIC KEY");
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read RSA public key from " + location, e);
        }
    }

    /** Ruta del sistema de archivos de una ubicación, o {@code null} si es un recurso del classpath u otro esquema. */
    static Path filePath(String location) {
        if (location.startsWith("classpath:")) return null;
        if (location.startsWith("file:")) return Path.of(location.substring("file:".length()));
        if (location.matches("^[a-zA-Z][a-zA-Z0-9+.-]+:/.*")) return null; // http:, jar:, etc.
        return Path.of(location);
    }

    /**
     * Genera un par nuevo y lo escribe en las dos rutas. Solo se llama cuando no existe ninguna de las dos:
     * si existiera una sola, generar la otra dejaría un par que no coincide.
     */
    static void generate(Path privatePath, Path publicPath) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(KEY_SIZE);
            KeyPair pair = generator.generateKeyPair();
            write(privatePath, "PRIVATE KEY", pair.getPrivate().getEncoded()); // PKCS#8
            write(publicPath, "PUBLIC KEY", pair.getPublic().getEncoded());    // X.509
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate the RSA key pair in " + privatePath.getParent(), e);
        }
    }

    private static void write(Path path, String type, byte[] der) throws Exception {
        if (path.getParent() != null) Files.createDirectories(path.getParent());
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
        Files.writeString(path, "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n",
                StandardCharsets.US_ASCII);
    }

    private static byte[] decode(String pem, String type) {
        String normalized = pem
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(normalized);
    }

    private static String readPem(ResourceLoader loader, String location) throws Exception {
        Path path = filePath(location);
        Resource resource = path != null ? new FileSystemResource(path) : loader.getResource(location);
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
