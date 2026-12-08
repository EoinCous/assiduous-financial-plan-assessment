package com.financialplanner.organisation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "organisation_members",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_organisation_members_organisation_user",
                columnNames = {"organisation_id", "user_id"}))
public class OrganisationMember {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16)
    private OrganisationRole role;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    protected OrganisationMember() {
    }

    private OrganisationMember(
            UUID id,
            UUID organisationId,
            UUID userId,
            OrganisationRole role,
            Instant joinedAt) {
        this.id = id;
        this.organisationId = organisationId;
        this.userId = userId;
        this.role = role;
        this.joinedAt = joinedAt;
    }

    public static OrganisationMember join(UUID organisationId, UUID userId, OrganisationRole role) {
        return new OrganisationMember(
                UUID.randomUUID(),
                organisationId,
                userId,
                role,
                Instant.now());
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganisationId() {
        return organisationId;
    }

    public UUID getUserId() {
        return userId;
    }

    public OrganisationRole getRole() {
        return role;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }
}
