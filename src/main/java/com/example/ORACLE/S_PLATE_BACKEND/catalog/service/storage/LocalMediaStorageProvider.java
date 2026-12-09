package com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Component
@ConditionalOnProperty(name = "app.media.provider", havingValue = "local", matchIfMissing = true)
public class LocalMediaStorageProvider implements MediaStorageProvider {

    private final Path uploadRoot;
    private final Environment environment;

    public LocalMediaStorageProvider(
            @Value("${app.uploads.dir:./uploads}") String uploadsDir,
            Environment environment
    ) {
        this.uploadRoot = Paths.get(uploadsDir).toAbsolutePath().normalize();
        this.environment = environment;
    }

    @PostConstruct
    public void rejectLocalStorageInProd() {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException(
                    "Local ephemeral media storage (app.media.provider=local) is forbidden in prod profile. " +
                    "Configure APP_MEDIA_PROVIDER=supabase or cloudinary."
            );
        }
    }

    public Path getUploadRoot() {
        return uploadRoot;
    }

    @Override
    public String providerName() {
        return "local";
    }

    @Override
    public StoredObject store(String objectKey, byte[] bytes, String contentType) {
        Path target = resolveSafePath(objectKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "MEDIA_UPLOAD_FAILED",
                    "Failed to store uploaded image locally");
        }
        String relativePath = "/uploads/" + objectKey.replace("\\", "/");
        return new StoredObject(objectKey, null, relativePath);
    }

    @Override
    public void delete(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        Path target = resolveSafePath(objectKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ignored) {
            // Best-effort cleanup
        }
    }

    private Path resolveSafePath(String objectKey) {
        String normalizedKey = objectKey.replace("\\", "/").replaceAll("^/+", "");
        Path target = uploadRoot.resolve(normalizedKey).normalize();
        if (!target.startsWith(uploadRoot)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FILE_PATH", "Invalid storage path");
        }
        return target;
    }
}
