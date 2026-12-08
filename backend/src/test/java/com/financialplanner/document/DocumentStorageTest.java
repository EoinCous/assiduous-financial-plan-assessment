package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentStorageTest {

    @Test
    void testStorageImplementationStoresRetrievesAndDeletesTenantScopedObjects() throws Exception {
        DocumentStorage storage = new InMemoryDocumentStorage();
        StorageKey key = new StorageKey(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        byte[] content = "synthetic test document".getBytes(StandardCharsets.UTF_8);

        storage.store(key, new ByteArrayInputStream(content), "text/plain", content.length);

        DocumentStorage.StoredObject stored = storage.retrieve(key).orElseThrow();
        assertThat(stored.contentType()).isEqualTo("text/plain");
        assertThat(stored.contentLength()).isEqualTo(content.length);
        assertThat(stored.content().readAllBytes()).containsExactly(content);
        assertThat(storage.temporaryDownloadUrl(key, Duration.ofMinutes(5))).isEmpty();
        assertThat(storage.delete(key)).isTrue();
        assertThat(storage.retrieve(key)).isEmpty();
        assertThat(storage.delete(key)).isFalse();
    }

    @Test
    void storageKeyHasStableOrganisationScopedRepresentation() {
        UUID organisationId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        UUID generatedId = UUID.randomUUID();

        assertThat(new StorageKey(organisationId, documentId, versionId, generatedId).value())
                .isEqualTo("organisations/" + organisationId + "/documents/" + documentId
                        + "/versions/" + versionId + "/" + generatedId);
    }

    private static final class InMemoryDocumentStorage implements DocumentStorage {

        private final Map<StorageKey, StoredValue> values = new HashMap<>();

        @Override
        public void store(StorageKey key, InputStream content, String contentType, long contentLength) {
            try {
                byte[] bytes = content.readAllBytes();
                if (bytes.length != contentLength) {
                    throw new IllegalArgumentException("Content length does not match the stored object.");
                }
                values.put(key, new StoredValue(contentType, bytes));
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }

        @Override
        public Optional<StoredObject> retrieve(StorageKey key) {
            return Optional.ofNullable(values.get(key))
                    .map(value -> new StoredObject(
                            value.contentType(),
                            value.content().length,
                            new ByteArrayInputStream(value.content())));
        }

        @Override
        public boolean delete(StorageKey key) {
            return values.remove(key) != null;
        }

        @Override
        public SignedUploadCapability createSignedUpload(
                StorageKey key,
                String contentType,
                long contentLength,
                Duration expiresIn) {
            return new SignedUploadCapability(key.value(), "test-upload-token", java.time.Instant.now().plus(expiresIn));
        }

        @Override
        public Optional<URI> temporaryDownloadUrl(StorageKey key, Duration expiresIn) {
            return Optional.empty();
        }

        private record StoredValue(String contentType, byte[] content) {
        }
    }
}
