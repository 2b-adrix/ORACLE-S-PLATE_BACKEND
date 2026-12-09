package com.example.ORACLE.S_PLATE_BACKEND.catalog.service;

import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage.LocalMediaStorageProvider;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage.MediaStorageProvider;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class MediaStorageService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
    private static final Map<String, String> CONTENT_TYPE_TO_EXT = Map.of(
            "image/jpeg", "jpg",
            "image/jpg", "jpg",
            "image/png", "png",
            "image/webp", "webp"
    );
    private static final Map<String, String> EXT_TO_CONTENT_TYPE = Map.of(
            "jpg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp"
    );
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");

    private final MediaStorageProvider storageProvider;

    public MediaStorageService(MediaStorageProvider storageProvider) {
        this.storageProvider = storageProvider;
    }

    public Path getUploadRoot() {
        if (storageProvider instanceof LocalMediaStorageProvider localProvider) {
            return localProvider.getUploadRoot();
        }
        return null;
    }

    public String getActiveProviderName() {
        return storageProvider.providerName();
    }

    public StoredMedia storeMenuImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Image file is required");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILE_TOO_LARGE", "Image file must be 5 MB or smaller");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MEDIA_READ_FAILED", "Unable to read uploaded file");
        }
        if (bytes.length == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Image file is required");
        }
        if (bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILE_TOO_LARGE", "Image file must be 5 MB or smaller");
        }

        String extension = resolveAndValidateExtension(file, bytes);
        String contentType = EXT_TO_CONTENT_TYPE.getOrDefault(extension, "application/octet-stream");
        String fileName = UUID.randomUUID() + "." + extension;
        String objectKey = "menu/" + fileName;

        MediaStorageProvider.StoredObject stored = storageProvider.store(objectKey, bytes, contentType);
        return new StoredMedia(
                fileName,
                stored.objectKey(),
                stored.relativePath(),
                stored.publicUrl(),
                bytes.length,
                storageProvider.providerName()
        );
    }

    public void deleteManagedMedia(String urlOrKey) {
        if (urlOrKey == null || urlOrKey.isBlank()) {
            return;
        }
        String trimmed = urlOrKey.trim();
        String key = extractObjectKey(trimmed);
        if (key != null && !key.isBlank()) {
            storageProvider.delete(key);
        }
    }

    private String extractObjectKey(String urlOrKey) {
        int uploadsIdx = urlOrKey.indexOf("/uploads/");
        if (uploadsIdx >= 0) {
            return urlOrKey.substring(uploadsIdx + "/uploads/".length());
        }
        int publicIdx = urlOrKey.indexOf("/storage/v1/object/public/");
        if (publicIdx >= 0) {
            String afterPublic = urlOrKey.substring(publicIdx + "/storage/v1/object/public/".length());
            int slash = afterPublic.indexOf('/');
            return slash > 0 && slash < afterPublic.length() - 1 ? afterPublic.substring(slash + 1) : null;
        }
        if (urlOrKey.contains("res.cloudinary.com") && urlOrKey.contains("/upload/")) {
            String afterUpload = urlOrKey.substring(urlOrKey.indexOf("/upload/") + "/upload/".length());
            if (afterUpload.startsWith("v") && afterUpload.indexOf('/') > 1) {
                afterUpload = afterUpload.substring(afterUpload.indexOf('/') + 1);
            }
            int dot = afterUpload.lastIndexOf('.');
            return dot > 0 ? afterUpload.substring(0, dot) : afterUpload;
        }
        if (!urlOrKey.contains("://") && !urlOrKey.startsWith("/")) {
            return urlOrKey;
        }
        return null;
    }

    private String resolveAndValidateExtension(MultipartFile file, byte[] bytes) {
        String declaredExt = null;
        String contentType = file.getContentType();
        if (contentType != null) {
            declaredExt = CONTENT_TYPE_TO_EXT.get(contentType.toLowerCase(Locale.ROOT).trim());
        }
        if (declaredExt == null) {
            String original = file.getOriginalFilename();
            if (original != null) {
                int dot = original.lastIndexOf('.');
                if (dot >= 0 && dot < original.length() - 1) {
                    String ext = original.substring(dot + 1).toLowerCase(Locale.ROOT).trim();
                    if (ALLOWED_EXTENSIONS.contains(ext)) {
                        declaredExt = "jpeg".equals(ext) ? "jpg" : ext;
                    }
                }
            }
        }
        if (declaredExt == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_IMAGE_TYPE",
                    "Only JPEG, PNG, and WEBP images are supported");
        }

        String detected = detectImageMagicType(bytes);
        if (detected == null || !detected.equals(declaredExt)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_CONTENT",
                    "File content does not match a valid JPEG, PNG, or WEBP image");
        }
        return detected;
    }

    private String detectImageMagicType(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return "png";
        }
        if (bytes.length >= 12) {
            String riff = new String(bytes, 0, 4, StandardCharsets.US_ASCII);
            String webp = new String(bytes, 8, 4, StandardCharsets.US_ASCII);
            if ("RIFF".equals(riff) && "WEBP".equals(webp)) {
                return "webp";
            }
        }
        return null;
    }

    public record StoredMedia(
            String fileName,
            String objectKey,
            String relativePath,
            String publicUrl,
            long sizeBytes,
            String provider
    ) {}
}
