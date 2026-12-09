package com.example.ORACLE.S_PLATE_BACKEND.catalog.controller;

import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.MediaStorageService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/seller/media")
@PreAuthorize("hasRole('SELLER')")
public class MediaUploadController {

    private final MediaStorageService mediaStorageService;

    public MediaUploadController(MediaStorageService mediaStorageService) {
        this.mediaStorageService = mediaStorageService;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadMenuImage(@RequestPart("file") MultipartFile file) {
        MediaStorageService.StoredMedia stored = mediaStorageService.storeMenuImage(file);
        String absoluteUrl = stored.publicUrl() != null && !stored.publicUrl().isBlank()
                ? stored.publicUrl()
                : ServletUriComponentsBuilder.fromCurrentContextPath()
                        .path(stored.relativePath())
                        .toUriString();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("fileName", stored.fileName());
        response.put("objectKey", stored.objectKey());
        response.put("relativePath", stored.relativePath() != null ? stored.relativePath() : "");
        response.put("imageUrl", absoluteUrl);
        response.put("sizeBytes", stored.sizeBytes());
        response.put("provider", stored.provider());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteMenuImage(@RequestParam("url") String url) {
        mediaStorageService.deleteManagedMedia(url);
        return ResponseEntity.noContent().build();
    }
}
