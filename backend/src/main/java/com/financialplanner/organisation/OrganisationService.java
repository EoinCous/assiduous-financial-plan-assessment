package com.financialplanner.organisation;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganisationService {

    private final OrganisationRepository organisationRepository;
    private final OrganisationMemberRepository memberRepository;

    public OrganisationService(
            OrganisationRepository organisationRepository,
            OrganisationMemberRepository memberRepository) {
        this.organisationRepository = organisationRepository;
        this.memberRepository = memberRepository;
    }

    @Transactional
    public OrganisationSummary createOrganisation(String name, UUID authenticatedUserId) {
        Organisation organisation = organisationRepository.save(
                Organisation.create(name.trim(), authenticatedUserId));
        OrganisationMember owner = memberRepository.save(OrganisationMember.join(
                organisation.getId(),
                authenticatedUserId,
                OrganisationRole.OWNER));
        return toSummary(organisation, owner.getRole());
    }

    @Transactional(readOnly = true)
    public List<OrganisationSummary> findMyOrganisations(UUID authenticatedUserId) {
        return organisationRepository.findAllForMember(authenticatedUserId);
    }

    private OrganisationSummary toSummary(Organisation organisation, OrganisationRole role) {
        return new OrganisationSummary(
                organisation.getId(),
                organisation.getName(),
                organisation.getCreatedAt(),
                role);
    }
}
