package com.financialplanner.document;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriUtils;

@Component
public class SupabaseDocumentStorage implements DocumentStorage {

    private static final TypeReference<Map<String, Object>> JSON_MAP = new TypeReference<>() {
    };

    private final SupabaseStorageProperties properties;
    private final DocumentUploadProperties uploadProperties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public SupabaseDocumentStorage(
            SupabaseStorageProperties properties,
            DocumentUploadProperties uploadProperties,
            ObjectMapper objectMapper,
            RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.uploadProperties = uploadProperties;
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder.build();
    }

    @Override
    public SignedUploadCapability createSignedUpload(
            StorageKey key,
            String contentType,
            long contentLength,
            Duration expiresIn) {
        requireValidExpiry(expiresIn);
        requireConfiguredBucket();
        if (contentLength <= 0 || contentLength > uploadProperties.maxFileSizeBytes()
                || !properties.allowedMimeTypes().contains(contentType)) {
            throw new IllegalArgumentException("Upload metadata is outside the configured storage limits.");
        }

        String path = encodedPath(key.value());
        Map<String, Object> response = executeJson(
                "POST",
                storageUri("object/upload/sign/" + properties.bucket() + "/" + path),
                Map.of(),
                false,
                true);
        Object token = response.get("token");
        if (!(token instanceof String tokenValue) || tokenValue.isBlank()) {
            throw new StorageNotReadyException("Supabase Storage did not issue an upload capability.");
        }
        return new SignedUploadCapability(
                key.value(),
                tokenValue,
                Instant.now().plus(Duration.ofHours(2)));
    }

    @Override
    public Optional<URI> temporaryDownloadUrl(StorageKey key, Duration expiresIn) {
        requireValidExpiry(expiresIn);
        requireConfiguredBucket();
        Map<String, Object> response = executeJson(
                "POST",
                storageUri("object/sign/" + properties.bucket() + "/" + encodedPath(key.value())),
                Map.of("expiresIn", expiresIn.toSeconds()),
                false,
                false);
        Object signedUrl = response.get("signedURL");
        if (!(signedUrl instanceof String value) || value.isBlank()) {
            throw new StorageNotReadyException("Supabase Storage did not issue a download capability.");
        }
        try {
            String absoluteUrl = value.startsWith("http")
                    ? value
                    : baseUrl() + (value.startsWith("/storage/v1") ? value : "/storage/v1" + value);
            return Optional.of(URI.create(absoluteUrl));
        } catch (IllegalArgumentException exception) {
            throw new StorageNotReadyException("Supabase Storage returned an invalid download capability.", exception);
        }
    }

    @Override
    public Optional<StoredObject> retrieve(StorageKey key) {
        requireConfiguredBucket();
        try {
            return restClient.get()
                    .uri(storageUri("object/" + properties.bucket() + "/" + encodedPath(key.value())))
                    .headers(this::setServiceHeaders)
                    .exchange((request, response) -> {
                        if (response.getStatusCode().value() == 404) {
                            return Optional.empty();
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw storageFailure(response.getStatusCode().value());
                        }
                        long declaredLength = response.getHeaders().getContentLength();
                        byte[] content = response.getBody().readNBytes(
                                Math.toIntExact(uploadProperties.maxFileSizeBytes() + 1));
                        if (content.length > uploadProperties.maxFileSizeBytes()) {
                            throw new DocumentValidationException(
                                    "The uploaded file exceeds the configured size limit.");
                        }
                        if (declaredLength >= 0 && declaredLength != content.length) {
                            throw new StorageNotReadyException(
                                    "Stored object size did not match its response metadata.");
                        }
                        String contentType = response.getHeaders().getContentType() == null
                                ? null
                                : response.getHeaders().getContentType().toString();
                        return Optional.of(new StoredObject(
                                contentType,
                                content.length,
                                new ByteArrayInputStream(content)));
                    });
        } catch (RestClientException exception) {
            throw new StorageNotReadyException("Supabase Storage could not be reached.", exception);
        }
    }

    @Override
    public void store(StorageKey key, InputStream content, String contentType, long contentLength) {
        requireConfiguredBucket();
        if (contentLength <= 0 || contentLength > uploadProperties.maxFileSizeBytes()) {
            throw new IllegalArgumentException("Upload size is outside the configured storage limits.");
        }
        if (!properties.allowedMimeTypes().contains(contentType)) {
            throw new IllegalArgumentException("The content type is not enabled for document storage.");
        }
        byte[] bytes;
        try {
            bytes = content.readNBytes(Math.toIntExact(uploadProperties.maxFileSizeBytes() + 1));
            if (bytes.length != contentLength || bytes.length > uploadProperties.maxFileSizeBytes()) {
                throw new IllegalArgumentException("Content length does not match the configured upload limits.");
            }
        } catch (IOException exception) {
            throw new StorageNotReadyException("Unable to read the object for storage.", exception);
        }
        try {
            restClient.put()
                    .uri(storageUri("object/" + properties.bucket() + "/" + encodedPath(key.value())))
                    .headers(headers -> {
                        setServiceHeaders(headers);
                        headers.setContentType(MediaType.parseMediaType(contentType));
                        headers.setContentLength(bytes.length);
                        headers.set("x-upsert", "false");
                    })
                    .body(bytes)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            throw new StorageNotReadyException("Supabase Storage rejected the object upload.", exception);
        }
    }

    @Override
    public boolean delete(StorageKey key) {
        requireConfiguredBucket();
        executeJson(
                "DELETE",
                storageUri("object/" + properties.bucket()),
                Map.of("prefixes", List.of(key.value())),
                false,
                false,
                true,
                true);
        return true;
    }

    @Override
    public Duration maximumSignedUploadLifetime() {
        return Duration.ofHours(2);
    }

    private void requireConfiguredBucket() {
        if (!properties.isConfigured()) {
            throw new StorageNotReadyException(
                    "Supabase Storage is not configured. Set the backend storage URL and service credential.");
        }
        Map<String, Object> bucket = executeJson(
                "GET",
                storageUri("bucket/" + properties.bucket()),
                null,
                true,
                false);
        if (!Boolean.FALSE.equals(bucket.get("public"))) {
            throw new StorageNotReadyException("The company-documents bucket must be private.");
        }
        Object sizeLimit = bucket.get("file_size_limit");
        if (!(sizeLimit instanceof Number number)
                || number.longValue() != properties.maxFileSizeBytes()) {
            throw new StorageNotReadyException(
                    "The company-documents bucket size limit does not match the backend configuration.");
        }
        Object mimeTypes = bucket.get("allowed_mime_types");
        if (!(mimeTypes instanceof List<?> actual)
                || !Set.copyOf(actual).equals(Set.copyOf(properties.allowedMimeTypes()))) {
            throw new StorageNotReadyException(
                    "The company-documents bucket MIME restrictions do not match the backend configuration.");
        }
    }

    private Map<String, Object> executeJson(
            String method,
            URI uri,
            Map<String, ?> body,
            boolean bucketRead,
            boolean noUpsert) {
        return executeJson(method, uri, body, bucketRead, noUpsert, false, false);
    }

    private Map<String, Object> executeJson(
            String method,
            URI uri,
            Map<String, ?> body,
            boolean bucketRead,
            boolean noUpsert,
            boolean missingObjectIsSuccess) {
        return executeJson(method, uri, body, bucketRead, noUpsert, missingObjectIsSuccess, false);
    }

    private Map<String, Object> executeJson(
            String method,
            URI uri,
            Map<String, ?> body,
            boolean bucketRead,
            boolean noUpsert,
            boolean missingObjectIsSuccess,
            boolean ignoreResponseBody) {
        RestClient.RequestBodySpec request = restClient.method(HttpMethod.valueOf(method))
                .uri(uri)
                .headers(headers -> {
                    setServiceHeaders(headers);
                    if (noUpsert) {
                        headers.set("x-upsert", "false");
                    }
                });
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        try {
            return request.exchange((requestMessage, response) -> {
                int status = response.getStatusCode().value();
                if (missingObjectIsSuccess && status == 404) {
                    return Map.of();
                }
                if (bucketRead && status == 404) {
                    throw new StorageNotReadyException(
                            "Supabase Storage bucket 'company-documents' is missing. Create it using docs/supabase-storage-setup.md.");
                }
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw storageFailure(status);
                }
                try {
                    byte[] responseBody = response.getBody().readAllBytes();
                    return responseBody.length == 0 || ignoreResponseBody
                            ? Map.of()
                            : objectMapper.readValue(responseBody, JSON_MAP);
                } catch (IOException exception) {
                    throw new StorageNotReadyException("Supabase Storage returned an invalid response.", exception);
                }
            });
        } catch (RestClientException exception) {
            throw new StorageNotReadyException("Supabase Storage could not be reached.", exception);
        }
    }

    private StorageNotReadyException storageFailure(int status) {
        return new StorageNotReadyException(
                status == 404
                        ? "The requested object or Storage bucket was not found."
                        : "Supabase Storage is unavailable or rejected the configured request (HTTP "
                                + status + ").");
    }

    private void setServiceHeaders(HttpHeaders headers) {
        headers.set("apikey", properties.serviceRoleKey());
        headers.setBearerAuth(properties.serviceRoleKey());
    }

    private URI storageUri(String path) {
        return URI.create(baseUrl() + "/storage/v1/" + path);
    }

    private String baseUrl() {
        return properties.url().replaceAll("/+$", "");
    }

    private static String encodedPath(String path) {
        return UriUtils.encodePath(path, StandardCharsets.UTF_8);
    }

    private static void requireValidExpiry(Duration expiresIn) {
        if (expiresIn == null || expiresIn.isZero() || expiresIn.isNegative()
                || expiresIn.compareTo(Duration.ofHours(1)) > 0) {
            throw new IllegalArgumentException("Signed URL expiry must be between 1 second and 1 hour.");
        }
    }
}
