package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class SupabaseDocumentStorageTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void checksPrivateBucketAndCreatesNonOverwriteObjectSpecificUploadCapability() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/bucket/company-documents", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("apikey")).isEqualTo("server-secret");
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer server-secret");
            respond(exchange, 200, """
                    {"public":false,"file_size_limit":1024,"allowed_mime_types":["text/csv"]}
                    """);
        });
        server.createContext("/storage/v1/object/upload/sign/", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("x-upsert")).isEqualTo("false");
            assertThat(exchange.getRequestURI().getPath())
                    .contains("/organisations/", "/documents/", "/versions/");
            respond(exchange, 200, """
                    {"url":"/object/upload/sign/company-documents/path?token=redacted","token":"signed-token"}
                    """);
        });
        server.start();

        SupabaseDocumentStorage storage = storage(serverBaseUrl(), "server-secret");
        StorageKey key = new StorageKey(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        DocumentStorage.SignedUploadCapability capability = storage.createSignedUpload(
                key, "text/csv", 12, Duration.ofMinutes(5));

        assertThat(capability.objectPath()).isEqualTo(key.value());
        assertThat(capability.token()).isEqualTo("signed-token");
        assertThat(capability.expiresAt()).isAfter(java.time.Instant.now().plusSeconds(7100));
    }

    @Test
    void reportsMissingBucketAsAReadinessFailure() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/bucket/company-documents",
                exchange -> respond(exchange, 404, "{\"message\":\"missing\"}"));
        server.start();

        assertThatThrownBy(() -> storage(serverBaseUrl(), "server-secret")
                        .createSignedUpload(
                                new StorageKey(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()),
                                "text/csv",
                                12,
                                Duration.ofMinutes(5)))
                .isInstanceOf(StorageNotReadyException.class)
                .hasMessageContaining("bucket 'company-documents' is missing");
    }

    @Test
    void refusesToIssueCapabilitiesForPublicOrMismatchedBuckets() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/bucket/company-documents", exchange -> respond(exchange, 200, """
                {"public":true,"file_size_limit":1024,"allowed_mime_types":["text/csv"]}
                """));
        server.start();

        assertThatThrownBy(() -> storage(serverBaseUrl(), "server-secret")
                        .createSignedUpload(
                                new StorageKey(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()),
                                "text/csv",
                                12,
                                Duration.ofMinutes(5)))
                .isInstanceOf(StorageNotReadyException.class)
                .hasMessageContaining("must be private");
    }

    @Test
    void deletesObjectWhenSupabaseReturnsArrayResponse() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/bucket/company-documents", exchange -> respond(exchange, 200, """
                {"public":false,"file_size_limit":1024,"allowed_mime_types":["text/csv"]}
                """));
        StorageKey key = new StorageKey(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        server.createContext("/storage/v1/object/company-documents", exchange -> {
            assertThat(exchange.getRequestMethod()).isEqualTo("DELETE");
            assertThat(new ObjectMapper().readTree(exchange.getRequestBody()).get("prefixes"))
                    .isEqualTo(new ObjectMapper().valueToTree(List.of(key.value())));
            respond(exchange, 200, """
                    [{"name":"deleted-object","bucket_id":"company-documents"}]
                    """);
        });
        server.start();

        assertThat(storage(serverBaseUrl(), "server-secret").delete(key)).isTrue();
    }

    @Test
    void rejectsAbsentPrivilegedConfigurationWithoutNetworkAccess() {
        SupabaseDocumentStorage storage = storage("", "");
        assertThatThrownBy(() -> storage.createSignedUpload(
                        new StorageKey(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()),
                        "text/csv",
                        12,
                        Duration.ofMinutes(5)))
                .isInstanceOf(StorageNotReadyException.class)
                .hasMessageContaining("not configured");
    }

    private SupabaseDocumentStorage storage(String url, String key) {
        return new SupabaseDocumentStorage(
                new SupabaseStorageProperties(
                        url,
                        key,
                        "company-documents",
                        1024,
                        List.of("text/csv")),
                new DocumentUploadProperties(1024, 4096, 20, 300),
                new ObjectMapper(),
                RestClient.builder());
    }

    private String serverBaseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
