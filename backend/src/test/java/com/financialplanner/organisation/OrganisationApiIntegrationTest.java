package com.financialplanner.organisation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.financialplanner.common.ApiResponse;
import com.financialplanner.common.security.AuthenticatedUserProvider;
import com.financialplanner.testsupport.TestJwtSupport;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(OrganisationApiIntegrationTest.AuthorisationTestController.class)
class OrganisationApiIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private OrganisationMemberRepository memberRepository;

    @Autowired
    private OrganisationRepository organisationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.issuer", () -> TestJwtSupport.ISSUER);
        registry.add("app.security.jwt.audience", () -> TestJwtSupport.AUDIENCE);
        registry.add("app.security.jwt.algorithm", () -> "RS256");
        registry.add("app.security.jwt.jwks-uri", TestJwtSupport::jwksUri);
    }

    @AfterAll
    static void stopJwksServer() {
        TestJwtSupport.stopJwksServer();
    }

    @Test
    void authenticatedUserCreatesOrganisationAndBecomesOwner() throws Exception {
        UUID userA = UUID.randomUUID();
        ResponseEntity<JsonNode> response = postOrganisation(userA, "{\"name\":\"Northwind Planning\"}");

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getBody().path("success").asBoolean()).isTrue();
        JsonNode data = response.getBody().path("data");
        UUID organisationId = UUID.fromString(data.path("id").asText());
        assertThat(data.path("name").asText()).isEqualTo("Northwind Planning");
        assertThat(data.path("role").asText()).isEqualTo("OWNER");

        OrganisationMember membership = memberRepository
                .findByOrganisationIdAndUserId(organisationId, userA)
                .orElseThrow();
        assertThat(membership.getRole()).isEqualTo(OrganisationRole.OWNER);

        UUID createdBy = jdbcTemplate.queryForObject(
                "SELECT created_by_user_id FROM organisations WHERE id = ?",
                UUID.class,
                organisationId);
        assertThat(createdBy).isEqualTo(userA);
    }

    @Test
    void userCanListOnlyTheirOwnOrganisationMemberships() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        UUID organisationA = createOrganisation(userA, "A's workspace");
        UUID organisationB = createOrganisation(userB, "B's workspace");

        JsonNode userAList = getMyOrganisations(userA).getBody().path("data");
        JsonNode userBList = getMyOrganisations(userB).getBody().path("data");

        assertThat(userAList.size()).isEqualTo(1);
        assertThat(userAList.get(0).path("id").asText()).isEqualTo(organisationA.toString());
        assertThat(userAList.get(0).path("role").asText()).isEqualTo("OWNER");
        assertThat(userBList.size()).isEqualTo(1);
        assertThat(userBList.get(0).path("id").asText()).isEqualTo(organisationB.toString());
        assertThat(userBList.toString()).doesNotContain(organisationA.toString());
    }

    @Test
    void rejectsCrossOrganisationAccessInBothDirections() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        UUID organisationA = createOrganisation(userA, "A's workspace");
        UUID organisationB = createOrganisation(userB, "B's workspace");

        ResponseEntity<JsonNode> userBAccess = getAnalysisAccess(userB, organisationA);
        ResponseEntity<JsonNode> userAAccess = getAnalysisAccess(userA, organisationB);

        assertForbidden(userBAccess);
        assertForbidden(userAAccess);
    }

    @Test
    void rejectsClientSuppliedOwnerAndAdminFields() throws Exception {
        UUID userId = UUID.randomUUID();
        List<String> forgedRequests = List.of(
                "{\"name\":\"Forged owner\",\"role\":\"OWNER\"}",
                "{\"name\":\"Forged admin\",\"role\":\"ADMIN\"}",
                "{\"name\":\"Forged identity\",\"createdBy\":\"" + userId
                        + "\",\"ownerId\":\"" + userId + "\",\"userId\":\"" + userId + "\"}");

        for (String request : forgedRequests) {
            ResponseEntity<JsonNode> response = postOrganisation(userId, request);
            assertThat(response.getStatusCode().value()).isEqualTo(400);
            assertThat(response.getHeaders().getContentType())
                    .isNotNull()
                    .matches(MediaType.APPLICATION_PROBLEM_JSON::isCompatibleWith);
        }
        assertThat(getMyOrganisations(userId).getBody().path("data").size()).isZero();
    }

    @Test
    void viewerCannotPerformAnalysisAndTenantQueriesRemainScoped() throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID organisationId = createOrganisation(ownerId, "Scoped workspace");
        UUID otherOrganisationId = createOrganisation(otherUserId, "Other workspace");
        memberRepository.save(OrganisationMember.join(
                organisationId,
                viewerId,
                OrganisationRole.VIEWER));

        assertForbidden(getAnalysisAccess(viewerId, organisationId));
        assertThat(memberRepository.findByOrganisationIdAndUserId(organisationId, otherUserId)).isEmpty();
        assertThat(memberRepository.findByOrganisationIdAndUserId(otherOrganisationId, viewerId)).isEmpty();

        List<OrganisationSummary> viewerOrganisations = organisationRepository.findAllForMember(viewerId);
        assertThat(viewerOrganisations).extracting(OrganisationSummary::id)
                .containsExactly(organisationId);
    }

    private UUID createOrganisation(UUID userId, String name) throws Exception {
        ResponseEntity<JsonNode> response = postOrganisation(
                userId,
                "{\"name\":\"" + name + "\"}");
        assertThat(response.getStatusCode().value()).isEqualTo(201);
        return UUID.fromString(response.getBody().path("data").path("id").asText());
    }

    private ResponseEntity<JsonNode> postOrganisation(UUID userId, String body) throws Exception {
        HttpHeaders headers = authenticatedHeaders(userId);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(
                "/api/v1/organisations",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                JsonNode.class);
    }

    private ResponseEntity<JsonNode> getMyOrganisations(UUID userId) {
        return restTemplate.exchange(
                "/api/v1/me/organisations",
                HttpMethod.GET,
                new HttpEntity<>(authenticatedHeaders(userId)),
                JsonNode.class);
    }

    private ResponseEntity<JsonNode> getAnalysisAccess(UUID userId, UUID organisationId) {
        return restTemplate.exchange(
                "/api/v1/test/organisations/" + organisationId + "/analyse",
                HttpMethod.GET,
                new HttpEntity<>(authenticatedHeaders(userId)),
                JsonNode.class);
    }

    private HttpHeaders authenticatedHeaders(UUID userId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(TestJwtSupport.token(userId));
        return headers;
    }

    private void assertForbidden(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody().path("type").asText()).isEqualTo("about:blank");
        assertThat(response.getBody().path("code").asText()).isEqualTo("ACCESS_DENIED");
    }

    @RestController
    static class AuthorisationTestController {

        private final OrganisationAuthorizationService authorizationService;
        private final AuthenticatedUserProvider authenticatedUserProvider;

        AuthorisationTestController(
                OrganisationAuthorizationService authorizationService,
                AuthenticatedUserProvider authenticatedUserProvider) {
            this.authorizationService = authorizationService;
            this.authenticatedUserProvider = authenticatedUserProvider;
        }

        @GetMapping("/api/v1/test/organisations/{organisationId}/analyse")
        ApiResponse<OrganisationContext> analyse(
                @PathVariable UUID organisationId) {
            UUID userId = authenticatedUserProvider.getRequiredUser().id();
            return ApiResponse.success(authorizationService.requirePermission(
                    userId,
                    organisationId,
                    OrganisationPermission.ANALYSE));
        }
    }
}
