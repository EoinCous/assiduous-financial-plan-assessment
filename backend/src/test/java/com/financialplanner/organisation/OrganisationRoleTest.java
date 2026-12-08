package com.financialplanner.organisation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OrganisationRoleTest {

    @Test
    void appliesRolePermissionMatrix() {
        assertThat(OrganisationRole.OWNER.allows(OrganisationPermission.VIEW)).isTrue();
        assertThat(OrganisationRole.OWNER.allows(OrganisationPermission.ANALYSE)).isTrue();
        assertThat(OrganisationRole.OWNER.allows(OrganisationPermission.ADMINISTER)).isTrue();
        assertThat(OrganisationRole.OWNER.allows(OrganisationPermission.OWNER_ONLY)).isTrue();

        assertThat(OrganisationRole.ADMIN.allows(OrganisationPermission.VIEW)).isTrue();
        assertThat(OrganisationRole.ADMIN.allows(OrganisationPermission.ANALYSE)).isTrue();
        assertThat(OrganisationRole.ADMIN.allows(OrganisationPermission.ADMINISTER)).isTrue();
        assertThat(OrganisationRole.ADMIN.allows(OrganisationPermission.OWNER_ONLY)).isFalse();

        assertThat(OrganisationRole.ANALYST.allows(OrganisationPermission.VIEW)).isTrue();
        assertThat(OrganisationRole.ANALYST.allows(OrganisationPermission.ANALYSE)).isTrue();
        assertThat(OrganisationRole.ANALYST.allows(OrganisationPermission.ADMINISTER)).isFalse();
        assertThat(OrganisationRole.ANALYST.allows(OrganisationPermission.OWNER_ONLY)).isFalse();

        assertThat(OrganisationRole.VIEWER.allows(OrganisationPermission.VIEW)).isTrue();
        assertThat(OrganisationRole.VIEWER.allows(OrganisationPermission.ANALYSE)).isFalse();
        assertThat(OrganisationRole.VIEWER.allows(OrganisationPermission.ADMINISTER)).isFalse();
        assertThat(OrganisationRole.VIEWER.allows(OrganisationPermission.OWNER_ONLY)).isFalse();
    }
}
