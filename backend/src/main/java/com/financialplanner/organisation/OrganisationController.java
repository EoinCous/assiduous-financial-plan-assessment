package com.financialplanner.organisation;

import com.financialplanner.common.ApiResponse;
import com.financialplanner.common.security.AuthenticatedUserProvider;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class OrganisationController {

    private final OrganisationService organisationService;
    private final AuthenticatedUserProvider authenticatedUserProvider;

    public OrganisationController(
            OrganisationService organisationService,
            AuthenticatedUserProvider authenticatedUserProvider) {
        this.organisationService = organisationService;
        this.authenticatedUserProvider = authenticatedUserProvider;
    }

    @PostMapping("/organisations")
    public ResponseEntity<ApiResponse<OrganisationSummary>> createOrganisation(
            @Valid @RequestBody CreateOrganisationRequest request) {
        OrganisationSummary organisation = organisationService.createOrganisation(
                request.name(),
                authenticatedUserProvider.getRequiredUser().id());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(organisation));
    }

    @GetMapping("/me/organisations")
    public ApiResponse<List<OrganisationSummary>> findMyOrganisations() {
        List<OrganisationSummary> organisations = organisationService.findMyOrganisations(
                authenticatedUserProvider.getRequiredUser().id());
        return ApiResponse.success(organisations);
    }
}
