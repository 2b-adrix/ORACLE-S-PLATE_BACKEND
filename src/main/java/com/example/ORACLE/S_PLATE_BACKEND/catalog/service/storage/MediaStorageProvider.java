package com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage;

public interface MediaStorageProvider {

    String providerName();

    StoredObject store(String objectKey, byte[] bytes, String contentType);

    void delete(String objectKey);

    record StoredObject(String objectKey, String publicUrl, String relativePath) {}
}
