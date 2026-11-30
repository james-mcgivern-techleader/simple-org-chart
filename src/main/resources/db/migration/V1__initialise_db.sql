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

CREATE TABLE profile_field_definition (
    id UUID PRIMARY KEY,
    stable_key VARCHAR(100) NOT NULL,
    origin VARCHAR(16) NOT NULL,
    system_field_shape VARCHAR(32),
    custom_field_type VARCHAR(32),
    label VARCHAR(200) NOT NULL,
    help_text VARCHAR(1000),
    display_section VARCHAR(32) NOT NULL,
    display_order INTEGER NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    user_hideable BOOLEAN NOT NULL,
    key_locked BOOLEAN NOT NULL,
    type_locked BOOLEAN NOT NULL,
    hideability_locked BOOLEAN NOT NULL,
    deletion_locked BOOLEAN NOT NULL,
    option_mutation_marker BIGINT NOT NULL DEFAULT 0,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_profile_field_definition_origin CHECK (origin IN ('SYSTEM', 'CUSTOM')),
    CONSTRAINT ck_profile_field_definition_system_shape CHECK (
        system_field_shape IS NULL OR system_field_shape IN (
            'SCALAR_TEXT', 'PHOTO', 'TAG_LIST', 'LINK_LIST', 'STRUCTURAL_REFERENCE', 'STRUCTURAL_COLLECTION'
        )
    ),
    CONSTRAINT ck_profile_field_definition_custom_type CHECK (
        custom_field_type IS NULL OR custom_field_type IN (
            'SHORT_TEXT', 'LONG_TEXT', 'DECIMAL', 'BOOLEAN', 'DATE', 'HTTPS_URL', 'EMAIL', 'PHONE',
            'SINGLE_SELECT', 'MULTI_SELECT'
        )
    ),
    CONSTRAINT ck_profile_field_definition_origin_metadata CHECK (
        (origin = 'SYSTEM' AND system_field_shape IS NOT NULL AND custom_field_type IS NULL)
        OR (origin = 'CUSTOM' AND system_field_shape IS NULL AND custom_field_type IS NOT NULL)
    ),
    CONSTRAINT ck_profile_field_definition_display_order CHECK (display_order >= 0),
    CONSTRAINT ck_profile_field_definition_option_mutation_marker CHECK (option_mutation_marker >= 0),
    CONSTRAINT ck_profile_field_definition_row_version CHECK (row_version >= 0)
);

CREATE UNIQUE INDEX ux_profile_field_definition_stable_key_lower
    ON profile_field_definition (LOWER(stable_key));
ALTER TABLE profile_field_definition
    ADD CONSTRAINT ux_profile_field_definition_id_custom_type UNIQUE (id, custom_field_type);
CREATE UNIQUE INDEX ux_profile_field_definition_active_label_lower
    ON profile_field_definition (LOWER(label)) WHERE active;
CREATE INDEX ix_profile_field_definition_active_display_order
    ON profile_field_definition (display_order, id) WHERE active;

CREATE TABLE profile_field_option (
    id UUID PRIMARY KEY,
    definition_id UUID NOT NULL,
    label VARCHAR(200) NOT NULL,
    display_order INTEGER NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_profile_field_option_definition
        FOREIGN KEY (definition_id) REFERENCES profile_field_definition (id),
    CONSTRAINT ck_profile_field_option_display_order CHECK (display_order >= 0),
    CONSTRAINT ck_profile_field_option_row_version CHECK (row_version >= 0)
);

CREATE UNIQUE INDEX ux_profile_field_option_definition_label_lower
    ON profile_field_option (definition_id, LOWER(label)) WHERE active;
ALTER TABLE profile_field_option
    ADD CONSTRAINT ux_profile_field_option_id_definition UNIQUE (id, definition_id);
CREATE INDEX ix_profile_field_option_definition_display_order
    ON profile_field_option (definition_id, display_order, id);

CREATE TABLE person_profile (
    person_id UUID PRIMARY KEY,
    preferred_name VARCHAR(200),
    pronouns VARCHAR(200),
    location VARCHAR(200),
    time_zone VARCHAR(100),
    phone VARCHAR(50),
    phone_digits VARCHAR(30),
    working_pattern VARCHAR(200),
    responsibilities VARCHAR(2000),
    update_marker BIGINT NOT NULL DEFAULT 0,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_person_profile_person
        FOREIGN KEY (person_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_person_profile_row_version CHECK (row_version >= 0),
    CONSTRAINT ck_person_profile_update_marker CHECK (update_marker >= 0),
    CONSTRAINT ck_person_profile_phone_digits CHECK (phone_digits IS NULL OR phone_digits ~ '^[0-9]{3,30}$')
);

CREATE TABLE person_profile_skill (
    person_id UUID NOT NULL,
    display_order INTEGER NOT NULL,
    value VARCHAR(200) NOT NULL,
    CONSTRAINT pk_person_profile_skill PRIMARY KEY (person_id, display_order),
    CONSTRAINT fk_person_profile_skill_profile
        FOREIGN KEY (person_id) REFERENCES person_profile (person_id) ON DELETE CASCADE,
    CONSTRAINT ck_person_profile_skill_order CHECK (display_order >= 0),
    CONSTRAINT ck_person_profile_skill_not_blank CHECK (value !~ '^[[:space:]]*$')
);
CREATE UNIQUE INDEX ux_person_profile_skill_value_lower ON person_profile_skill (person_id, LOWER(value));

CREATE TABLE person_profile_expertise (
    person_id UUID NOT NULL,
    display_order INTEGER NOT NULL,
    value VARCHAR(200) NOT NULL,
    CONSTRAINT pk_person_profile_expertise PRIMARY KEY (person_id, display_order),
    CONSTRAINT fk_person_profile_expertise_profile
        FOREIGN KEY (person_id) REFERENCES person_profile (person_id) ON DELETE CASCADE,
    CONSTRAINT ck_person_profile_expertise_order CHECK (display_order >= 0),
    CONSTRAINT ck_person_profile_expertise_not_blank CHECK (value !~ '^[[:space:]]*$')
);
CREATE UNIQUE INDEX ux_person_profile_expertise_value_lower ON person_profile_expertise (person_id, LOWER(value));

CREATE TABLE person_profile_link (
    id UUID PRIMARY KEY,
    person_id UUID NOT NULL,
    link_type VARCHAR(16) NOT NULL,
    label VARCHAR(200) NOT NULL,
    url VARCHAR(2000) NOT NULL,
    display_order INTEGER NOT NULL,
    CONSTRAINT fk_person_profile_link_profile
        FOREIGN KEY (person_id) REFERENCES person_profile (person_id) ON DELETE CASCADE,
    CONSTRAINT ck_person_profile_link_type CHECK (link_type IN ('SLACK', 'TEAMS', 'LINKEDIN', 'INTERNAL', 'OTHER')),
    CONSTRAINT ck_person_profile_link_order CHECK (display_order >= 0),
    CONSTRAINT ck_person_profile_link_label_not_blank CHECK (label !~ '^[[:space:]]*$'),
    CONSTRAINT ck_person_profile_link_https CHECK (url ~* '^https://'),
    CONSTRAINT ux_person_profile_link_display_order UNIQUE (person_id, display_order) DEFERRABLE INITIALLY DEFERRED
);

CREATE TABLE person_field_visibility (
    id UUID PRIMARY KEY,
    person_id UUID NOT NULL,
    field_definition_id UUID NOT NULL,
    visibility VARCHAR(32) NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_person_field_visibility_person
        FOREIGN KEY (person_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_person_field_visibility_definition
        FOREIGN KEY (field_definition_id) REFERENCES profile_field_definition (id),
    CONSTRAINT ck_person_field_visibility_visibility CHECK (visibility = 'HIDDEN_FROM_DIRECTORY'),
    CONSTRAINT ck_person_field_visibility_row_version CHECK (row_version >= 0),
    CONSTRAINT ux_person_field_visibility_person_definition UNIQUE (person_id, field_definition_id)
);
CREATE INDEX ix_person_field_visibility_person ON person_field_visibility (person_id, field_definition_id);

CREATE TABLE person_custom_field_value (
    id UUID PRIMARY KEY,
    person_id UUID NOT NULL,
    definition_id UUID NOT NULL,
    custom_value_type VARCHAR(32) NOT NULL,
    short_text_value VARCHAR(200),
    long_text_value VARCHAR(2000),
    decimal_value NUMERIC(30,10),
    boolean_value BOOLEAN,
    date_value DATE,
    https_url_value VARCHAR(2000),
    email_value VARCHAR(320),
    phone_value VARCHAR(50),
    phone_digits VARCHAR(30),
    single_option_id UUID,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_person_custom_field_value_person
        FOREIGN KEY (person_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_person_custom_field_value_definition_type
        FOREIGN KEY (definition_id, custom_value_type)
        REFERENCES profile_field_definition (id, custom_field_type),
    CONSTRAINT fk_person_custom_field_value_single_option_definition
        FOREIGN KEY (single_option_id, definition_id)
        REFERENCES profile_field_option (id, definition_id),
    CONSTRAINT ux_person_custom_field_value_person_definition UNIQUE (person_id, definition_id),
    CONSTRAINT ux_person_custom_field_value_id_definition UNIQUE (id, definition_id),
    CONSTRAINT ck_person_custom_field_value_type CHECK (custom_value_type IN (
        'SHORT_TEXT', 'LONG_TEXT', 'DECIMAL', 'BOOLEAN', 'DATE', 'HTTPS_URL', 'EMAIL', 'PHONE',
        'SINGLE_SELECT', 'MULTI_SELECT'
    )),
    CONSTRAINT ck_person_custom_field_value_phone_digits
        CHECK (phone_digits IS NULL OR phone_digits ~ '^[0-9]{3,30}$'),
    CONSTRAINT ck_person_custom_field_value_exactly_one CHECK (
        (custom_value_type = 'SHORT_TEXT' AND short_text_value IS NOT NULL
            AND long_text_value IS NULL AND decimal_value IS NULL AND boolean_value IS NULL AND date_value IS NULL
            AND https_url_value IS NULL AND email_value IS NULL AND phone_value IS NULL AND phone_digits IS NULL
            AND single_option_id IS NULL)
        OR (custom_value_type = 'LONG_TEXT' AND long_text_value IS NOT NULL
            AND short_text_value IS NULL AND decimal_value IS NULL AND boolean_value IS NULL AND date_value IS NULL
            AND https_url_value IS NULL AND email_value IS NULL AND phone_value IS NULL AND phone_digits IS NULL
            AND single_option_id IS NULL)
        OR (custom_value_type = 'DECIMAL' AND decimal_value IS NOT NULL
            AND short_text_value IS NULL AND long_text_value IS NULL AND boolean_value IS NULL AND date_value IS NULL
            AND https_url_value IS NULL AND email_value IS NULL AND phone_value IS NULL AND phone_digits IS NULL
            AND single_option_id IS NULL)
        OR (custom_value_type = 'BOOLEAN' AND boolean_value IS NOT NULL
            AND short_text_value IS NULL AND long_text_value IS NULL AND decimal_value IS NULL AND date_value IS NULL
            AND https_url_value IS NULL AND email_value IS NULL AND phone_value IS NULL AND phone_digits IS NULL
            AND single_option_id IS NULL)
        OR (custom_value_type = 'DATE' AND date_value IS NOT NULL
            AND short_text_value IS NULL AND long_text_value IS NULL AND decimal_value IS NULL AND boolean_value IS NULL
            AND https_url_value IS NULL AND email_value IS NULL AND phone_value IS NULL AND phone_digits IS NULL
            AND single_option_id IS NULL)
        OR (custom_value_type = 'HTTPS_URL' AND https_url_value IS NOT NULL
            AND short_text_value IS NULL AND long_text_value IS NULL AND decimal_value IS NULL AND boolean_value IS NULL
            AND date_value IS NULL AND email_value IS NULL AND phone_value IS NULL AND phone_digits IS NULL
            AND single_option_id IS NULL)
        OR (custom_value_type = 'EMAIL' AND email_value IS NOT NULL
            AND short_text_value IS NULL AND long_text_value IS NULL AND decimal_value IS NULL AND boolean_value IS NULL
            AND date_value IS NULL AND https_url_value IS NULL AND phone_value IS NULL AND phone_digits IS NULL
            AND single_option_id IS NULL)
        OR (custom_value_type = 'PHONE' AND phone_value IS NOT NULL AND phone_digits IS NOT NULL
            AND short_text_value IS NULL AND long_text_value IS NULL AND decimal_value IS NULL AND boolean_value IS NULL
            AND date_value IS NULL AND https_url_value IS NULL AND email_value IS NULL AND single_option_id IS NULL)
        OR (custom_value_type = 'SINGLE_SELECT' AND single_option_id IS NOT NULL
            AND short_text_value IS NULL AND long_text_value IS NULL AND decimal_value IS NULL AND boolean_value IS NULL
            AND date_value IS NULL AND https_url_value IS NULL AND email_value IS NULL AND phone_value IS NULL
            AND phone_digits IS NULL)
        OR (custom_value_type = 'MULTI_SELECT'
            AND short_text_value IS NULL AND long_text_value IS NULL AND decimal_value IS NULL AND boolean_value IS NULL
            AND date_value IS NULL AND https_url_value IS NULL AND email_value IS NULL AND phone_value IS NULL
            AND phone_digits IS NULL AND single_option_id IS NULL)
    ),
    CONSTRAINT ck_person_custom_field_value_row_version CHECK (row_version >= 0)
);
CREATE INDEX ix_person_custom_field_value_definition ON person_custom_field_value (definition_id, person_id);

CREATE TABLE person_custom_field_value_option (
    id UUID PRIMARY KEY,
    value_id UUID NOT NULL,
    definition_id UUID NOT NULL,
    option_id UUID NOT NULL,
    CONSTRAINT fk_person_custom_field_value_option_value
        FOREIGN KEY (value_id, definition_id)
        REFERENCES person_custom_field_value (id, definition_id) ON DELETE CASCADE,
    CONSTRAINT fk_person_custom_field_value_option_option
        FOREIGN KEY (option_id, definition_id)
        REFERENCES profile_field_option (id, definition_id),
    CONSTRAINT ux_person_custom_field_value_option UNIQUE (value_id, option_id)
);
CREATE INDEX ix_person_custom_field_value_option_option ON person_custom_field_value_option (option_id, value_id);

INSERT INTO profile_field_definition (
    id, stable_key, origin, system_field_shape, label, display_section, display_order,
    active, user_hideable, key_locked, type_locked, hideability_locked, deletion_locked
) VALUES
    ('00000000-0000-0000-0000-000000000001', 'fullName', 'SYSTEM', 'SCALAR_TEXT', 'Full name', 'IDENTITY', 1,
        TRUE, FALSE, TRUE, TRUE, TRUE, TRUE),
    ('00000000-0000-0000-0000-000000000002', 'preferredName', 'SYSTEM', 'SCALAR_TEXT', 'Preferred name', 'IDENTITY', 2,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-000000000003', 'pronouns', 'SYSTEM', 'SCALAR_TEXT', 'Pronouns', 'IDENTITY', 3,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-000000000004', 'email', 'SYSTEM', 'SCALAR_TEXT', 'Email', 'CONTACT', 4,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-000000000005', 'supplierName', 'SYSTEM', 'SCALAR_TEXT', 'Supplier name', 'EMPLOYMENT', 5,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-000000000006', 'photo', 'SYSTEM', 'PHOTO', 'Photo', 'IDENTITY', 6,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-000000000007', 'location', 'SYSTEM', 'SCALAR_TEXT', 'Location', 'AVAILABILITY', 7,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-000000000008', 'timeZone', 'SYSTEM', 'SCALAR_TEXT', 'Time zone', 'AVAILABILITY', 8,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-000000000009', 'phone', 'SYSTEM', 'SCALAR_TEXT', 'Phone', 'CONTACT', 9,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-00000000000a', 'workingPattern', 'SYSTEM', 'SCALAR_TEXT', 'Working pattern', 'AVAILABILITY', 10,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-00000000000b', 'responsibilities', 'SYSTEM', 'SCALAR_TEXT', 'Responsibilities', 'PROFILE', 11,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-00000000000c', 'skills', 'SYSTEM', 'TAG_LIST', 'Skills', 'PROFILE', 12,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-00000000000d', 'expertise', 'SYSTEM', 'TAG_LIST', 'Expertise', 'PROFILE', 13,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-00000000000e', 'links', 'SYSTEM', 'LINK_LIST', 'Links', 'PROFILE', 14,
        TRUE, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('00000000-0000-0000-0000-00000000000f', 'jobRole', 'SYSTEM', 'STRUCTURAL_REFERENCE', 'Job role', 'ORGANISATION', 15,
        TRUE, FALSE, TRUE, TRUE, TRUE, TRUE),
    ('00000000-0000-0000-0000-000000000010', 'team', 'SYSTEM', 'STRUCTURAL_REFERENCE', 'Team', 'ORGANISATION', 16,
        TRUE, FALSE, TRUE, TRUE, TRUE, TRUE),
    ('00000000-0000-0000-0000-000000000011', 'managerChain', 'SYSTEM', 'STRUCTURAL_COLLECTION', 'Manager chain', 'ORGANISATION', 17,
        TRUE, FALSE, TRUE, TRUE, TRUE, TRUE),
    ('00000000-0000-0000-0000-000000000012', 'directReports', 'SYSTEM', 'STRUCTURAL_COLLECTION', 'Direct reports', 'ORGANISATION', 18,
        TRUE, FALSE, TRUE, TRUE, TRUE, TRUE),
    ('00000000-0000-0000-0000-000000000013', 'teamPeers', 'SYSTEM', 'STRUCTURAL_COLLECTION', 'Team peers', 'ORGANISATION', 19,
        TRUE, FALSE, TRUE, TRUE, TRUE, TRUE);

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

-- One logical document per person; scopes are independently chunked below PostgreSQL's vector ceiling.
CREATE TABLE directory_person_search (
    person_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    display_name_folded TEXT NOT NULL,
    directory_text TEXT NOT NULL,
    admin_text TEXT NOT NULL
);
CREATE INDEX directory_person_search_display_folded_person_id ON directory_person_search(display_name_folded, person_id);
CREATE TABLE directory_person_search_chunk (
    person_id UUID NOT NULL REFERENCES directory_person_search(person_id) ON DELETE CASCADE,
    scope VARCHAR(9) NOT NULL CHECK (scope IN ('DIRECTORY','ADMIN')),
    chunk_number BIGINT NOT NULL,
    source_text TEXT NOT NULL CHECK (octet_length(source_text) <= 34304),
    document TSVECTOR GENERATED ALWAYS AS (to_tsvector('simple', source_text)) STORED,
    PRIMARY KEY (person_id, scope, chunk_number)
);
CREATE INDEX directory_person_search_directory_document_gin ON directory_person_search_chunk USING gin(document) WHERE scope='DIRECTORY';
CREATE INDEX directory_person_search_admin_document_gin ON directory_person_search_chunk USING gin(document) WHERE scope='ADMIN';
CREATE INDEX ix_person_field_visibility_definition ON person_field_visibility(field_definition_id, person_id);

-- Processed 512x512 JPEG only; originals and metadata never enter persistence.
CREATE TABLE person_photo (
    person_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    image_bytes BYTEA NOT NULL CHECK (octet_length(image_bytes) BETWEEN 1 AND 196608),
    digest VARCHAR(64) NOT NULL CHECK (digest ~ '^[0-9a-f]{64}$')
);
