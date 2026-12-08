package com.financialplanner.organisation;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateOrganisationRequest(
        @NotBlank @Size(max = 255) String name) {

    @JsonAnySetter
    public void rejectUnknownProperty(String property, JsonNode value) {
        throw new IllegalArgumentException("Unexpected request property.");
    }
}
