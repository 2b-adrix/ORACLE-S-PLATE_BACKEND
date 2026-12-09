package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.MediaStorageService;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage.CloudinaryMediaStorageProvider;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage.LocalMediaStorageProvider;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage.MediaStorageProvider;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage.SupabaseMediaStorageProvider;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import tools.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockMultipartFile;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class MediaStorageProvidersTest {

    @Test
    void localStorageProviderRejectsProdProfile() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("dummy", "1");
        prodEnv.setActiveProfiles("prod");
        LocalMediaStorageProvider provider = new LocalMediaStorageProvider("./target/test-uploads", prodEnv);
        assertThrows(IllegalStateException.class, provider::rejectLocalStorageInProd);
    }

    @Test
    void mediaStorageServiceRejectsSpoofedContentTypeAndOversizeFiles() {
        LocalMediaStorageProvider local = new LocalMediaStorageProvider("./target/test-uploads", new MockEnvironment());
        MediaStorageService service = new MediaStorageService(local);

        MockMultipartFile spoofedPng = new MockMultipartFile(
                "file", "fake.png", "image/png", "not-actually-png".getBytes(StandardCharsets.UTF_8));
        ApiException magicEx = assertThrows(ApiException.class, () -> service.storeMenuImage(spoofedPng));
        assertEquals("INVALID_IMAGE_CONTENT", magicEx.getErrorCode());

        byte[] oversized = new byte[5 * 1024 * 1024 + 128];
        MockMultipartFile tooBig = new MockMultipartFile("file", "big.png", "image/png", oversized);
        ApiException sizeEx = assertThrows(ApiException.class, () -> service.storeMenuImage(tooBig));
        assertEquals("FILE_TOO_LARGE", sizeEx.getErrorCode());
    }

    @Test
    void cloudinaryProviderSignsUploadAndDeletes() throws Exception {
        AtomicReference<String> lastPath = new AtomicReference<>();
        AtomicReference<String> lastBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", exchange -> {
            byte[] reqBytes = exchange.getRequestBody().readAllBytes();
            lastPath.set(exchange.getRequestURI().getPath());
            lastBody.set(new String(reqBytes, StandardCharsets.UTF_8));
            byte[] resp = """
                    {"public_id":"oracles_plate/menu/test-id","secure_url":"https://res.cloudinary.com/demo/image/upload/v1/oracles_plate/menu/test-id.png"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            CloudinaryMediaStorageProvider provider = new CloudinaryMediaStorageProvider(
                    "demo", "key-123", "secret-xyz", "oracles_plate", baseUrl, 10, new ObjectMapper());
            provider.validateConfiguration();

            byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
            MediaStorageProvider.StoredObject stored = provider.store("menu/test-id.png", png, "image/png");
            assertEquals("/demo/image/upload", lastPath.get());
            assertTrue(lastBody.get().contains("name=\"signature\""));
            assertEquals("https://res.cloudinary.com/demo/image/upload/v1/oracles_plate/menu/test-id.png", stored.publicUrl());

            provider.delete("oracles_plate/menu/test-id");
            assertEquals("/demo/image/destroy", lastPath.get());
            assertTrue(lastBody.get().contains("signature="));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void supabaseProviderUploadsWithServiceRoleAndDeletes() throws Exception {
        AtomicReference<String> lastMethod = new AtomicReference<>();
        AtomicReference<String> lastPath = new AtomicReference<>();
        AtomicReference<String> lastAuth = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            lastMethod.set(exchange.getRequestMethod());
            lastPath.set(exchange.getRequestURI().getPath());
            lastAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] resp = "{\"Key\":\"menu-media/menu/test.png\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            SupabaseMediaStorageProvider provider = new SupabaseMediaStorageProvider(
                    baseUrl, "service-role-test", "menu-media", 10);
            provider.validateConfiguration();

            byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
            MediaStorageProvider.StoredObject stored = provider.store("menu/test.png", png, "image/png");
            assertEquals("POST", lastMethod.get());
            assertEquals("/storage/v1/object/menu-media/menu/test.png", lastPath.get());
            assertEquals("Bearer service-role-test", lastAuth.get());
            assertEquals(baseUrl + "/storage/v1/object/public/menu-media/menu/test.png", stored.publicUrl());

            provider.delete("menu/test.png");
            assertEquals("DELETE", lastMethod.get());
            assertEquals("/storage/v1/object/menu-media/menu/test.png", lastPath.get());
        } finally {
            server.stop(0);
        }
    }
}
