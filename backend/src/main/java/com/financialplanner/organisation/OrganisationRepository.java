package com.financialplanner.organisation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface OrganisationRepository extends Repository<Organisation, UUID> {

    <S extends Organisation> S save(S organisation);

    @Query("""
            select new com.financialplanner.organisation.OrganisationSummary(
                o.id, o.name, o.createdAt, m.role)
            from Organisation o, OrganisationMember m
            where m.organisationId = o.id
              and m.userId = :userId
            order by o.createdAt asc, o.id asc
            """)
    List<OrganisationSummary> findAllForMember(@Param("userId") UUID userId);
}
