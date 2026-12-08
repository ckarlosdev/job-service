package com.hmbrandt.job_management_service.report.changeorder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;

/**
 * Lee del disco la imagen de una firma ({@code OrderSignature.filePath = /uploads/signatures/<archivo>.png})
 * y la devuelve como data URI para incrustarla en el PDF, sin pasar por HTTP.
 * <p>
 * Solo lee archivos PNG dentro de {@code application.upload.dir} y de tamaño acotado. Si la firma no se puede
 * leer, devuelve vacío y el documento muestra "Signature unavailable" en lugar de fallar.
 */
@Component
public class SignatureImageLoader {

    private static final Logger log = LoggerFactory.getLogger(SignatureImageLoader.class);

    static final String PUBLIC_PATH_PREFIX = "/uploads/signatures/";
    static final long MAX_SIGNATURE_BYTES = 2L * 1024 * 1024;
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final Path uploadDir;

    public SignatureImageLoader(@Value("${application.upload.dir}") String uploadDir) {
        this.uploadDir = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    public Optional<String> loadAsDataUri(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return Optional.empty();
        }
        String fileName = filePath.startsWith(PUBLIC_PATH_PREFIX)
                ? filePath.substring(PUBLIC_PATH_PREFIX.length())
                : filePath;

        try {
            Path file = uploadDir.resolve(fileName).normalize();
            if (!file.startsWith(uploadDir) || !Files.isRegularFile(file)) {
                log.warn("Signature file not available: {}", filePath);
                return Optional.empty();
            }
            if (Files.size(file) > MAX_SIGNATURE_BYTES) {
                log.warn("Signature file exceeds {} bytes: {}", MAX_SIGNATURE_BYTES, filePath);
                return Optional.empty();
            }
            byte[] bytes = Files.readAllBytes(file);
            if (!isPng(bytes)) {
                log.warn("Signature file is not a PNG image: {}", filePath);
                return Optional.empty();
            }
            return Optional.of("data:image/png;base64," + Base64.getEncoder().encodeToString(bytes));
        } catch (IOException | InvalidPathException ex) {
            log.warn("Could not read signature file {}: {}", filePath, ex.getMessage());
            return Optional.empty();
        }
    }

    private static boolean isPng(byte[] bytes) {
        return bytes.length > PNG_SIGNATURE.length
                && Arrays.equals(bytes, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length);
    }
}
