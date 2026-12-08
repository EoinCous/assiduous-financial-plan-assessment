package com.financialplanner.organisation;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganisationAuthorizationService {

    private final OrganisationMemberRepository memberRepository;

    public OrganisationAuthorizationService(OrganisationMemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    @Transactional(readOnly = true)
    public OrganisationContext requirePermission(
            UUID userId,
            UUID organisationId,
            OrganisationPermission permission) {
        OrganisationMember member = memberRepository
                .findByOrganisationIdAndUserId(organisationId, userId)
                .orElseThrow(OrganisationAccessDeniedException::new);
        if (!member.getRole().allows(permission)) {
            throw new OrganisationAccessDeniedException();
        }
        return new OrganisationContext(organisationId, userId, member.getRole());
    }
}
