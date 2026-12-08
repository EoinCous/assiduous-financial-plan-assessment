package com.financialplanner.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.financialplanner.common.security.AuthenticatedUserProvider;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(JwtSecurityIntegrationTest.TestEndpoints.class)
class JwtSecurityIntegrationTest {

    private static final String ISSUER = "https://issuer.test.invalid/auth/v1";
    private static final String AUDIENCE = "authenticated";
    private static final String KEY_ID = "slice-one-test-key";
    private static final RSAKey SIGNING_KEY = generateKey(KEY_ID);
    private static final RSAKey OTHER_SIGNING_KEY = generateKey("other-test-key");
    private static final HttpServer JWKS_SERVER = startJwksServer();

    @Autowired
    private TestRestTemplate restTemplate;

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.issuer", () -> ISSUER);
        registry.add("app.security.jwt.audience", () -> AUDIENCE);
        registry.add("app.security.jwt.algorithm", () -> "RS256");
        registry.add("app.security.jwt.jwks-uri", JwtSecurityIntegrationTest::jwksUri);
    }

    @AfterAll
    static void stopJwksServer() {
        JWKS_SERVER.stop(0);
    }

    @Test
    void acceptsValidSignedTokenAndExtractsUuidSubject() throws Exception {
        UUID userId = UUID.randomUUID();
        ResponseEntity<JsonNode> response = get(
                "/api/v1/test/current-user",
                token(SIGNING_KEY, ISSUER, AUDIENCE, Instant.now().plusSeconds(300), null, userId));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody().path("userId").asText()).isEqualTo(userId.toString());
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isNotBlank();
    }

    @Test
    void rejectsInvalidSignature() throws Exception {
        assertUnauthorized(token(
                OTHER_SIGNING_KEY,
                ISSUER,
                AUDIENCE,
                Instant.now().plusSeconds(300),
                null,
                UUID.randomUUID()));
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        assertUnauthorized(token(
                SIGNING_KEY,
                ISSUER,
                AUDIENCE,
                Instant.now().minusSeconds(120),
                null,
                UUID.randomUUID()));
    }

    @Test
    void rejectsTokenWithIncorrectIssuer() throws Exception {
        assertUnauthorized(token(
                SIGNING_KEY,
                "https://other-issuer.test.invalid",
                AUDIENCE,
                Instant.now().plusSeconds(300),
                null,
                UUID.randomUUID()));
    }

    @Test
    void rejectsTokenWithIncorrectAudience() throws Exception {
        assertUnauthorized(token(
                SIGNING_KEY,
                ISSUER,
                "other-audience",
                Instant.now().plusSeconds(300),
                null,
                UUID.randomUUID()));
    }

    @Test
    void rejectsTokenThatIsNotYetValid() throws Exception {
        assertUnauthorized(token(
                SIGNING_KEY,
                ISSUER,
                AUDIENCE,
                Instant.now().plusSeconds(300),
                Instant.now().plusSeconds(120),
                UUID.randomUUID()));
    }

    @Test
    void rejectsMalformedAndMissingBearerTokens() {
        assertUnauthorized(null);
        assertUnauthorized("not.a.jwt");
    }

    @Test
    void documentUploadInitiationRequiresAuthentication() {
        ResponseEntity<JsonNode> response = restTemplate.postForEntity(
                "/api/v1/organisations/" + UUID.randomUUID() + "/documents/upload-requests",
                Map.of(),
                JsonNode.class);
        assertProblem(response, 401, "AUTHENTICATION_REQUIRED");
    }

    @Test
    void returnsForbiddenProblemForInsufficientMethodAuthority() throws Exception {
        ResponseEntity<JsonNode> response = get(
                "/api/v1/test/forbidden",
                token(SIGNING_KEY, ISSUER, AUDIENCE, Instant.now().plusSeconds(300), null, UUID.randomUUID()));

        assertProblem(response, 403, "ACCESS_DENIED");
        assertThat(response.getBody().path("detail").asText()).doesNotContain("authority");
    }

    @Test
    void returnsNotFoundProblemWithoutInternalDetails() throws Exception {
        ResponseEntity<JsonNode> response = get(
                "/api/v1/test/no-such-resource",
                token(SIGNING_KEY, ISSUER, AUDIENCE, Instant.now().plusSeconds(300), null, UUID.randomUUID()));

        assertProblem(response, 404, "RESOURCE_NOT_FOUND");
    }

    @Test
    void returnsSafeInternalServerProblem() throws Exception {
        ResponseEntity<JsonNode> response = get(
                "/api/v1/test/failure",
                token(SIGNING_KEY, ISSUER, AUDIENCE, Instant.now().plusSeconds(300), null, UUID.randomUUID()));

        assertProblem(response, 500, "INTERNAL_SERVER_ERROR");
        assertThat(response.getBody().path("detail").asText())
                .doesNotContain("database-password", "internal-stack-trace");
    }

    @Test
    void healthEndpointsArePublicAndExposeNoDetails() {
        for (String path : new String[] {
                "/api/v1/health",
                "/actuator/health",
                "/actuator/health/liveness",
                "/actuator/health/readiness"
        }) {
            ResponseEntity<JsonNode> response = restTemplate.getForEntity(path, JsonNode.class);
            assertThat(response.getStatusCode().value()).isEqualTo(200);
            assertThat(response.getBody().toString()).doesNotContain("components", "details", "jdbc:");
        }

        ResponseEntity<JsonNode> info = restTemplate.getForEntity("/actuator/info", JsonNode.class);
        assertThat(info.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void rejectsUnapprovedCorsOrigin() {
        HttpHeaders headers = new HttpHeaders();
        headers.setOrigin("https://unapproved.example");
        headers.setAccessControlRequestMethod(HttpMethod.GET);
        headers.setAccessControlRequestHeaders(java.util.List.of(HttpHeaders.AUTHORIZATION));

        ResponseEntity<String> response = restTemplate.exchange(
                "/api/v1/test/current-user",
                HttpMethod.OPTIONS,
                new HttpEntity<>(headers),
                String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getHeaders().getAccessControlAllowOrigin()).isNull();
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isNotBlank();
    }

    @Test
    void allowsConfiguredCorsOriginAndRequiredRequestHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setOrigin("http://localhost:5173");
        headers.setAccessControlRequestMethod(HttpMethod.GET);
        headers.setAccessControlRequestHeaders(java.util.List.of(
                HttpHeaders.AUTHORIZATION,
                HttpHeaders.CONTENT_TYPE,
                "X-Correlation-ID",
                "Idempotency-Key"));

        ResponseEntity<String> response = restTemplate.exchange(
                "/api/v1/test/current-user",
                HttpMethod.OPTIONS,
                new HttpEntity<>(headers),
                String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getAccessControlAllowOrigin()).isEqualTo("http://localhost:5173");
        assertThat(response.getHeaders().getAccessControlAllowHeaders())
                .contains(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, "X-Correlation-ID");
    }

    @Test
    void returnsAndEchoesCorrelationId() throws Exception {
        String suppliedId = "trace-client_123";
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token(
                SIGNING_KEY,
                ISSUER,
                AUDIENCE,
                Instant.now().plusSeconds(300),
                null,
                UUID.randomUUID()));
        headers.set("X-Correlation-ID", suppliedId);
        ResponseEntity<JsonNode> response = restTemplate.exchange(
                "/api/v1/test/current-user",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                JsonNode.class);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isEqualTo(suppliedId);
    }

    private void assertUnauthorized(String jwt) {
        ResponseEntity<JsonNode> response = get("/api/v1/test/current-user", jwt);
        assertProblem(response, 401, "AUTHENTICATION_REQUIRED");
        assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer");
    }

    private ResponseEntity<JsonNode> get(String path, String jwt) {
        HttpHeaders headers = new HttpHeaders();
        if (jwt != null) {
            headers.setBearerAuth(jwt);
        }
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private void assertProblem(ResponseEntity<JsonNode> response, int status, String code) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType())
                .isNotNull()
                .matches(MediaType.APPLICATION_PROBLEM_JSON::isCompatibleWith);
        assertThat(response.getBody().path("type").asText()).isEqualTo("about:blank");
        assertThat(response.getBody().path("status").asInt()).isEqualTo(status);
        assertThat(response.getBody().path("title").asText()).isNotBlank();
        assertThat(response.getBody().path("detail").asText()).isNotBlank();
        assertThat(response.getBody().path("instance").asText()).startsWith("/api/v1/");
        assertThat(response.getBody().path("code").asText()).isEqualTo(code);
        assertThat(response.getBody().path("correlationId").asText()).isNotBlank();
        assertThat(response.getHeaders().getFirst("X-Correlation-ID"))
                .isEqualTo(response.getBody().path("correlationId").asText());
    }

    private static String token(
            RSAKey signingKey,
            String issuer,
            String audience,
            Instant expiresAt,
            Instant notBefore,
            UUID subject) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(subject.toString())
                .audience(audience)
                .issueTime(Date.from(Instant.now().minusSeconds(1)))
                .expirationTime(Date.from(expiresAt));
        if (notBefore != null) {
            claims.notBeforeTime(Date.from(notBefore));
        }

        SignedJWT signedJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY_ID).build(),
                claims.build());
        JWSSigner signer = new RSASSASigner(signingKey);
        signedJwt.sign(signer);
        return signedJwt.serialize();
    }

    private static RSAKey generateKey(String keyId) {
        try {
            return new RSAKeyGenerator(2048).keyID(keyId).generate();
        } catch (JOSEException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static HttpServer startJwksServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/jwks", exchange -> {
                byte[] response = new JWKSet(SIGNING_KEY.toPublicJWK())
                        .toString()
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
                exchange.sendResponseHeaders(200, response.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(response);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static String jwksUri() {
        return "http://127.0.0.1:" + JWKS_SERVER.getAddress().getPort() + "/jwks";
    }

    @RestController
    static class TestEndpoints {

        private final AuthenticatedUserProvider authenticatedUserProvider;

        TestEndpoints(AuthenticatedUserProvider authenticatedUserProvider) {
            this.authenticatedUserProvider = authenticatedUserProvider;
        }

        @GetMapping("/api/v1/test/current-user")
        Map<String, String> currentUser() {
            return Map.of("userId", authenticatedUserProvider.getRequiredUser().id().toString());
        }

        @GetMapping("/api/v1/test/forbidden")
        @PreAuthorize("hasAuthority('test:allowed')")
        Map<String, String> forbidden() {
            return Map.of("result", "should not be accessible");
        }

        @GetMapping("/api/v1/test/failure")
        Map<String, String> failure() {
            throw new IllegalStateException("database-password=secret internal-stack-trace");
        }
    }
}
