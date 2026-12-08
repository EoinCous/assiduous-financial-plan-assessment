ALTER TABLE organisations
    ADD COLUMN created_by_user_id UUID NOT NULL;

CREATE TABLE organisation_members (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role VARCHAR(16) NOT NULL,
    joined_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_organisation_members_organisation
        FOREIGN KEY (organisation_id) REFERENCES organisations (id) ON DELETE CASCADE,
    CONSTRAINT uq_organisation_members_organisation_user
        UNIQUE (organisation_id, user_id),
    CONSTRAINT ck_organisation_members_role
        CHECK (role IN ('OWNER', 'ADMIN', 'ANALYST', 'VIEWER'))
);

CREATE INDEX idx_organisation_members_user_id
    ON organisation_members (user_id);

CREATE INDEX idx_organisation_members_organisation_role
    ON organisation_members (organisation_id, role);
