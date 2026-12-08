package com.financialplanner.organisation;

import java.util.UUID;

public record OrganisationContext(UUID organisationId, UUID userId, OrganisationRole role) {
}
