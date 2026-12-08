package com.financialplanner.document;

import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/**
 * Provider-neutral storage port. Keys are server-generated and tenant-scoped.
 */
public interface DocumentStorage {

    /**
     * Consumes the supplied stream without closing it; the caller owns the stream.
     */
    void store(StorageKey key, InputStream content, String contentType, long contentLength);

    Optional<StoredObject> retrieve(StorageKey key);

    boolean delete(StorageKey key);

    /**
     * Returns empty when temporary links are unsupported; implementations should reject
     * zero or negative expiry durations.
     */
    Optional<URI> temporaryDownloadUrl(StorageKey key, Duration expiresIn);

    record StoredObject(String contentType, long contentLength, InputStream content) {
    }
}
