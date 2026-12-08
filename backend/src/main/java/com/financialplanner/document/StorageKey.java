package com.financialplanner.document;

import java.util.UUID;
import java.util.regex.Pattern;

public record StorageKey(
        UUID organisationId,
        UUID documentId,
        UUID versionId,
        UUID generatedId) {

    private static final Pattern PATH_PATTERN = Pattern.compile(
            "^organisations/([0-9a-fA-F-]{36})/documents/([0-9a-fA-F-]{36})/versions/([0-9a-fA-F-]{36})/([0-9a-fA-F-]{36})$");

    public StorageKey {
        if (organisationId == null || documentId == null || versionId == null || generatedId == null) {
            throw new IllegalArgumentException("Organisation, document, version, and generated IDs are required.");
        }
    }

    public String value() {
        return "organisations/" + organisationId + "/documents/" + documentId
                + "/versions/" + versionId + "/" + generatedId;
    }

    public static StorageKey fromValue(String value) {
        var matcher = PATH_PATTERN.matcher(value == null ? "" : value);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("The stored object key is invalid.");
        }
        return new StorageKey(
                UUID.fromString(matcher.group(1)),
                UUID.fromString(matcher.group(2)),
                UUID.fromString(matcher.group(3)),
                UUID.fromString(matcher.group(4)));
    }
}
