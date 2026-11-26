CREATE TABLE job_role (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL
);

CREATE UNIQUE INDEX ux_job_role_name_lower ON job_role (LOWER(name));

CREATE TABLE team (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    colour VARCHAR(7) NOT NULL DEFAULT '#ffffff',
    CONSTRAINT ck_team_colour_hex CHECK (colour ~ '^#[0-9a-f]{6}$')
);

CREATE UNIQUE INDEX ux_team_name_lower ON team (LOWER(name));

CREATE TABLE org_position (
    id UUID PRIMARY KEY,
    manager_position_id UUID,
    team_id UUID,
    job_role_id UUID NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_org_position_manager
        FOREIGN KEY (manager_position_id) REFERENCES org_position (id),
    CONSTRAINT fk_org_position_team
        FOREIGN KEY (team_id) REFERENCES team (id),
    CONSTRAINT fk_org_position_job_role
        FOREIGN KEY (job_role_id) REFERENCES job_role (id),
    CONSTRAINT ck_org_position_not_own_manager
        CHECK (manager_position_id IS NULL OR manager_position_id <> id)
);

CREATE INDEX ix_org_position_manager_order ON org_position (manager_position_id, id);
CREATE INDEX ix_org_position_team_order ON org_position (team_id, id);

CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    full_name VARCHAR(200) NOT NULL,
    email VARCHAR(320) NOT NULL,
    position_id UUID,
    supplier_name VARCHAR(200),
    onboarding_state VARCHAR(32) NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_app_user_position
        FOREIGN KEY (position_id) REFERENCES org_position (id),
    CONSTRAINT ck_app_user_onboarding_state
        CHECK (onboarding_state IN ('PROVISIONED', 'PROFILE_PENDING', 'COMPLETE')),
    CONSTRAINT ck_app_user_position_required
        CHECK (position_id IS NOT NULL OR onboarding_state = 'PROVISIONED')
);

CREATE UNIQUE INDEX ux_app_user_email_lower ON app_user (LOWER(email));
ALTER TABLE app_user ADD CONSTRAINT ux_app_user_position_id UNIQUE (position_id) DEFERRABLE INITIALLY IMMEDIATE;

-- V1 is the consolidated development baseline: recreate existing local volumes after checksum changes.
CREATE INDEX ix_app_user_mcp_person_order ON app_user (LOWER(full_name), LOWER(email), id);
CREATE INDEX ix_app_user_mcp_position_order ON app_user (position_id, LOWER(full_name), LOWER(email), id);

CREATE TABLE app_user_role (
    user_id UUID NOT NULL,
    role VARCHAR(32) NOT NULL,
    PRIMARY KEY (user_id, role),
    CONSTRAINT fk_app_user_role_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_app_user_role_role CHECK (role IN ('USER', 'ADMIN'))
);

CREATE TABLE user_identity (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE,
    issuer VARCHAR(500) NOT NULL,
    subject VARCHAR(500) NOT NULL,
    CONSTRAINT fk_user_identity_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_identity_issuer_not_blank CHECK (issuer !~ '^[[:space:]]*$'),
    CONSTRAINT ck_user_identity_subject_not_blank CHECK (subject !~ '^[[:space:]]*$'),
    CONSTRAINT uk_user_identity_issuer_subject UNIQUE (issuer, subject)
);

CREATE TABLE application_setup (
    id INTEGER PRIMARY KEY,
    organisation_revision BIGINT NOT NULL DEFAULT 0,
    owner_user_id UUID,
    step VARCHAR(32) NOT NULL,
    job_role_id UUID,
    team_id UUID,
    CONSTRAINT ck_application_setup_singleton CHECK (id = 1),
    CONSTRAINT ck_application_setup_organisation_revision
        CHECK (organisation_revision >= 0),
    CONSTRAINT ck_application_setup_step CHECK (
        step IN ('UNCLAIMED', 'JOB_ROLE', 'TEAM', 'PROFILE', 'COMPLETE')
    ),
    CONSTRAINT ck_application_setup_state CHECK (
        (step = 'UNCLAIMED' AND owner_user_id IS NULL AND job_role_id IS NULL AND team_id IS NULL)
        OR (step = 'JOB_ROLE' AND owner_user_id IS NOT NULL AND job_role_id IS NULL AND team_id IS NULL)
        OR (step = 'TEAM' AND owner_user_id IS NOT NULL AND job_role_id IS NOT NULL AND team_id IS NULL)
        OR (step = 'PROFILE' AND owner_user_id IS NOT NULL AND job_role_id IS NOT NULL)
        OR step = 'COMPLETE'
    ),
    CONSTRAINT fk_application_setup_owner
        FOREIGN KEY (owner_user_id) REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT fk_application_setup_job_role
        FOREIGN KEY (job_role_id) REFERENCES job_role (id) ON DELETE SET NULL,
    CONSTRAINT fk_application_setup_team
        FOREIGN KEY (team_id) REFERENCES team (id) ON DELETE SET NULL
);

INSERT INTO application_setup (id, step)
VALUES (1, 'UNCLAIMED');

CREATE TABLE user_import_confirmation_receipt (
    actor_id UUID NOT NULL,
    idempotency_key UUID NOT NULL,
    request_fingerprint BYTEA NOT NULL,
    preview_id UUID NOT NULL,
    created_users INTEGER NOT NULL,
    updated_users INTEGER NOT NULL,
    created_job_roles INTEGER NOT NULL,
    created_teams INTEGER NOT NULL,
    organisation_revision BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_user_import_confirmation_receipt PRIMARY KEY (actor_id, idempotency_key),
    CONSTRAINT uk_user_import_confirmation_receipt_preview UNIQUE (preview_id),
    CONSTRAINT ck_user_import_receipt_fingerprint_length CHECK (octet_length(request_fingerprint) = 32),
    CONSTRAINT ck_user_import_receipt_created_users CHECK (created_users >= 0),
    CONSTRAINT ck_user_import_receipt_updated_users CHECK (updated_users >= 0),
    CONSTRAINT ck_user_import_receipt_created_job_roles CHECK (created_job_roles >= 0),
    CONSTRAINT ck_user_import_receipt_created_teams CHECK (created_teams >= 0),
    CONSTRAINT ck_user_import_receipt_organisation_revision CHECK (organisation_revision >= 0)
);

CREATE TABLE organisation_import_confirmation_receipt (
    actor_id UUID NOT NULL,
    idempotency_key UUID NOT NULL,
    request_fingerprint BYTEA NOT NULL,
    preview_id UUID NOT NULL,
    created_people INTEGER NOT NULL,
    updated_people INTEGER NOT NULL,
    created_positions INTEGER NOT NULL CONSTRAINT ck_organisation_import_receipt_created_positions CHECK (created_positions >= 0),
    updated_positions INTEGER NOT NULL CONSTRAINT ck_organisation_import_receipt_updated_positions CHECK (updated_positions >= 0),
    vacant_positions INTEGER NOT NULL CONSTRAINT ck_organisation_import_receipt_vacant_positions CHECK (vacant_positions >= 0),
    created_job_roles INTEGER NOT NULL,
    created_teams INTEGER NOT NULL,
    recoloured_teams INTEGER NOT NULL,
    organisation_revision BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_organisation_import_confirmation_receipt PRIMARY KEY (actor_id, idempotency_key),
    CONSTRAINT uk_organisation_import_confirmation_receipt_preview UNIQUE (preview_id),
    CONSTRAINT ck_organisation_import_receipt_fingerprint_length CHECK (octet_length(request_fingerprint) = 32),
    CONSTRAINT ck_organisation_import_receipt_created_people CHECK (created_people >= 0),
    CONSTRAINT ck_organisation_import_receipt_updated_people CHECK (updated_people >= 0),
    CONSTRAINT ck_organisation_import_receipt_created_job_roles CHECK (created_job_roles >= 0),
    CONSTRAINT ck_organisation_import_receipt_created_teams CHECK (created_teams >= 0),
    CONSTRAINT ck_organisation_import_receipt_recoloured_teams CHECK (recoloured_teams >= 0),
    CONSTRAINT ck_organisation_import_receipt_organisation_revision CHECK (organisation_revision >= 0)
);
