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

CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    full_name VARCHAR(200) NOT NULL,
    email VARCHAR(320) NOT NULL,
    manager_id UUID,
    team_id UUID,
    job_role_id UUID,
    supplier_name VARCHAR(200),
    onboarding_state VARCHAR(32) NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_app_user_manager
        FOREIGN KEY (manager_id) REFERENCES app_user (id),
    CONSTRAINT fk_app_user_team
        FOREIGN KEY (team_id) REFERENCES team (id),
    CONSTRAINT fk_app_user_job_role
        FOREIGN KEY (job_role_id) REFERENCES job_role (id),
    CONSTRAINT ck_app_user_onboarding_state
        CHECK (onboarding_state IN ('PROVISIONED', 'PROFILE_PENDING', 'COMPLETE')),
    CONSTRAINT ck_app_user_job_role_required
        CHECK (job_role_id IS NOT NULL OR onboarding_state = 'PROVISIONED')
);

CREATE UNIQUE INDEX ux_app_user_email_lower ON app_user (LOWER(email));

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
