package com.financialplanner.organisation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "organisations")
public class Organisation {

    @Id
    private UUID id;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private UUID createdByUserId;

    protected Organisation() {
    }

    private Organisation(UUID id, String name, Instant createdAt, UUID createdByUserId) {
        this.id = id;
        this.name = name;
        this.createdAt = createdAt;
        this.createdByUserId = createdByUserId;
    }

    public static Organisation create(String name, UUID createdByUserId) {
        return new Organisation(UUID.randomUUID(), name, Instant.now(), createdByUserId);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedByUserId() {
        return createdByUserId;
    }
}
