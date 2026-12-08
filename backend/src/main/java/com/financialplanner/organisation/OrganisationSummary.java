package com.financialplanner.organisation;

import java.time.Instant;
import java.util.UUID;

public record OrganisationSummary(UUID id, String name, Instant createdAt, OrganisationRole role) {
}
