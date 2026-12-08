package com.financialplanner.organisation;

public enum OrganisationRole {
    OWNER,
    ADMIN,
    ANALYST,
    VIEWER;

    public boolean allows(OrganisationPermission permission) {
        return switch (permission) {
            case VIEW -> true;
            case ANALYSE -> this != VIEWER;
            case ADMINISTER -> this == OWNER || this == ADMIN;
            case OWNER_ONLY -> this == OWNER;
        };
    }
}
