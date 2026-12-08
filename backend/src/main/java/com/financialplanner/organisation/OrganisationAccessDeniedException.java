package com.financialplanner.organisation;

import org.springframework.security.access.AccessDeniedException;

public class OrganisationAccessDeniedException extends AccessDeniedException {

    public OrganisationAccessDeniedException() {
        super("You are not permitted to access this organisation.");
    }
}
