package com.financialplanner.organisation;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface OrganisationMemberRepository extends Repository<OrganisationMember, UUID> {

    <S extends OrganisationMember> S save(S member);

    Optional<OrganisationMember> findByOrganisationIdAndUserId(UUID organisationId, UUID userId);
}
