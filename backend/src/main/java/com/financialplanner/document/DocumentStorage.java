package com.financialplanner.document;

import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;

public interface DocumentStorage {

    void store(StorageKey key, InputStream content, String contentType, long contentLength);

    Optional<StoredObject> retrieve(StorageKey key);

    boolean delete(StorageKey key);

    default Duration maximumSignedUploadLifetime() {
        return Duration.ZERO;
    }

    SignedUploadCapability createSignedUpload(StorageKey key, String contentType, long contentLength, Duration expiresIn);

    Optional<URI> temporaryDownloadUrl(StorageKey key, Duration expiresIn);

    record SignedUploadCapability(String objectPath, String token, java.time.Instant expiresAt) {
    }

    record StoredObject(String contentType, long contentLength, InputStream content) {
    }
}
