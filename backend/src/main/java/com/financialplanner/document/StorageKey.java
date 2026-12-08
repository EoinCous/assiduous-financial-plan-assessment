package com.financialplanner.document;

import java.util.UUID;

public record StorageKey(UUID organisationId, UUID objectId) {

    public StorageKey {
        if (organisationId == null || objectId == null) {
            throw new IllegalArgumentException("Organisation and object IDs are required.");
        }
    }

    public String value() {
        return "organisations/" + organisationId + "/documents/" + objectId;
    }
}
