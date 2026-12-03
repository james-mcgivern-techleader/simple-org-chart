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
    )
);

-- Completed setup IDs are permanent provenance, not live references to deletable organisation rows.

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

-- Immutable history envelopes and events. Only the cursor and range execution results are mutable.
-- Actor/correlation UUIDs deliberately do not reference live users or transient import workflows.
CREATE TABLE organisation_change_set (
    id UUID PRIMARY KEY,
    revision BIGINT NOT NULL,
    committed_at TIMESTAMPTZ NOT NULL,
    actor_id UUID NOT NULL,
    actor_display_name VARCHAR(255) NOT NULL CHECK (actor_display_name !~ '^[[:space:]]*$'),
    kind VARCHAR(16) NOT NULL,
    source VARCHAR(32) NOT NULL,
    command_id UUID,
    import_preview_id UUID,
    receipt_id UUID,
    parent_change_set_id UUID,
    parent_revision BIGINT,
    parent_kind VARCHAR(16) GENERATED ALWAYS AS (CASE WHEN parent_revision=0 THEN 'BASELINE' ELSE 'ORDINARY' END) STORED,
    undoes_change_set_id UUID,
    redoes_change_set_id UUID,
    target_change_set_id UUID GENERATED ALWAYS AS (coalesce(undoes_change_set_id, redoes_change_set_id)) STORED,
    target_revision BIGINT,
    target_kind VARCHAR(16) GENERATED ALWAYS AS ('ORDINARY') STORED,
    summary_arguments JSONB NOT NULL,
    CONSTRAINT ux_history_revision UNIQUE (revision),
    CONSTRAINT ux_history_id_kind UNIQUE (id, kind),
    CONSTRAINT ux_history_id_revision_kind UNIQUE (id, revision, kind),
    CONSTRAINT ux_history_control_target UNIQUE (id, kind, revision, target_change_set_id),
    CONSTRAINT ck_history_revision CHECK (revision >= 0),
    CONSTRAINT ck_history_kind CHECK (kind IN ('BASELINE','ORDINARY','UNDO','REDO')),
    CONSTRAINT ck_history_source CHECK (source IN ('AUTHENTICATION','ADMINISTRATOR_EDIT','SELF_SERVICE_EDIT',
        'CSV_USER_IMPORT','ORGANISATION_JSON_IMPORT','UNDO','REDO')),
    CONSTRAINT ck_history_baseline CHECK ((kind='BASELINE') = (revision=0)),
    CONSTRAINT ck_history_parent CHECK (
        (kind='BASELINE' AND parent_change_set_id IS NULL AND parent_revision IS NULL)
        OR (kind<>'BASELINE' AND parent_change_set_id IS NOT NULL AND parent_revision IS NOT NULL
            AND parent_revision >= 0 AND parent_revision < revision)),
    CONSTRAINT ck_history_targets CHECK (
        (kind IN ('BASELINE','ORDINARY') AND source NOT IN ('UNDO','REDO')
            AND undoes_change_set_id IS NULL AND redoes_change_set_id IS NULL AND target_revision IS NULL)
        OR (kind='UNDO' AND source='UNDO' AND undoes_change_set_id IS NOT NULL
            AND redoes_change_set_id IS NULL AND target_revision IS NOT NULL AND target_revision >= 0 AND target_revision < revision)
        OR (kind='REDO' AND source='REDO' AND redoes_change_set_id IS NOT NULL
            AND undoes_change_set_id IS NULL AND target_revision IS NOT NULL AND target_revision >= 0 AND target_revision < revision)),
    CONSTRAINT ck_history_summary CHECK (jsonb_typeof(summary_arguments)='object' AND octet_length(summary_arguments::text)<=1048576),
    CONSTRAINT fk_history_parent FOREIGN KEY (parent_change_set_id,parent_revision,parent_kind)
        REFERENCES organisation_change_set(id,revision,kind) ON DELETE RESTRICT,
    CONSTRAINT fk_history_target FOREIGN KEY (target_change_set_id,target_revision,target_kind)
        REFERENCES organisation_change_set(id,revision,kind) ON DELETE RESTRICT
);
CREATE INDEX ix_history_revision_desc ON organisation_change_set(revision DESC);
CREATE INDEX ix_history_time_desc ON organisation_change_set(committed_at DESC,revision DESC);
CREATE INDEX ix_history_parent ON organisation_change_set(parent_change_set_id,revision);

CREATE TABLE organisation_change_event (
    change_set_id UUID NOT NULL,
    event_sequence INTEGER NOT NULL,
    stable_type VARCHAR(128) NOT NULL CHECK (stable_type !~ '^[[:space:]]*$'),
    schema_version INTEGER NOT NULL,
    subject_type VARCHAR(64) NOT NULL CHECK (subject_type !~ '^[[:space:]]*$'),
    subject_id UUID NOT NULL,
    payload JSONB NOT NULL,
    CONSTRAINT pk_organisation_change_event PRIMARY KEY (change_set_id,event_sequence),
    CONSTRAINT ck_history_event_sequence CHECK (event_sequence>=0),
    CONSTRAINT ck_history_event_version CHECK (schema_version>0),
    CONSTRAINT ck_history_event_payload CHECK (jsonb_typeof(payload)='object' AND octet_length(payload::text)<=1048576),
    CONSTRAINT fk_history_event_change_set FOREIGN KEY (change_set_id) REFERENCES organisation_change_set(id) ON DELETE RESTRICT
);
CREATE INDEX ix_history_event_subject ON organisation_change_event(subject_type,subject_id,change_set_id);

CREATE TABLE organisation_history_checkpoint (
    revision BIGINT NOT NULL,
    reason VARCHAR(16) NOT NULL,
    schema_version INTEGER NOT NULL,
    payload JSONB NOT NULL,
    CONSTRAINT pk_history_checkpoint PRIMARY KEY (revision,reason),
    CONSTRAINT ck_history_checkpoint_reason CHECK (reason IN ('BASELINE','PRE_IMPORT','PERIODIC')),
    CONSTRAINT ck_history_checkpoint_baseline CHECK (reason<>'BASELINE' OR revision=0),
    CONSTRAINT ck_history_checkpoint_version CHECK (schema_version>0),
    CONSTRAINT ck_history_checkpoint_payload CHECK (jsonb_typeof(payload)='object' AND octet_length(payload::text)<=1024),
    CONSTRAINT fk_history_checkpoint_revision FOREIGN KEY (revision) REFERENCES organisation_change_set(revision) ON DELETE RESTRICT
);

-- Fragments precede their manifest inside a single transaction. The deferred FK ensures
-- no orphan fragments can commit; the manifest is only appended after serialization succeeds.
CREATE TABLE organisation_history_checkpoint_fragment (
    revision BIGINT NOT NULL,
    reason VARCHAR(20) NOT NULL,
    fragment_index BIGINT NOT NULL CHECK (fragment_index>=0),
    schema_version INTEGER NOT NULL CHECK (schema_version>0),
    byte_length INTEGER NOT NULL CHECK (byte_length BETWEEN 1 AND 16777216),
    sha256 VARCHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    payload BYTEA NOT NULL CHECK (octet_length(payload) BETWEEN 1 AND 16777216),
    PRIMARY KEY (revision,reason,fragment_index),
    FOREIGN KEY (revision,reason) REFERENCES organisation_history_checkpoint(revision,reason)
        ON DELETE RESTRICT DEFERRABLE INITIALLY DEFERRED
);

CREATE TABLE organisation_history_blob (
    digest VARCHAR(64) PRIMARY KEY,
    image_bytes BYTEA NOT NULL,
    CONSTRAINT ck_history_blob_digest CHECK (digest ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_history_blob_length CHECK (octet_length(image_bytes) BETWEEN 1 AND 196608),
    CONSTRAINT ck_history_blob_hash CHECK (encode(sha256(image_bytes),'hex')=digest)
);

CREATE TABLE organisation_history_cursor (
    id INTEGER PRIMARY KEY,
    revision BIGINT NOT NULL,
    active_change_set_id UUID NOT NULL,
    active_revision BIGINT NOT NULL,
    active_kind VARCHAR(16) GENERATED ALWAYS AS (CASE WHEN active_revision=0 THEN 'BASELINE' ELSE 'ORDINARY' END) STORED,
    next_redo_change_set_id UUID,
    redo_kind VARCHAR(16) GENERATED ALWAYS AS ('ORDINARY') STORED,
    CONSTRAINT ck_history_cursor_singleton CHECK (id=1),
    CONSTRAINT ck_history_cursor_active CHECK (active_revision>=0 AND active_revision<=revision),
    CONSTRAINT ck_history_cursor_distinct CHECK (next_redo_change_set_id IS NULL OR next_redo_change_set_id<>active_change_set_id),
    CONSTRAINT fk_history_cursor_revision FOREIGN KEY (revision) REFERENCES organisation_change_set(revision) ON DELETE RESTRICT,
    CONSTRAINT fk_history_cursor_active FOREIGN KEY (active_change_set_id,active_revision,active_kind)
        REFERENCES organisation_change_set(id,revision,kind) ON DELETE RESTRICT,
    CONSTRAINT fk_history_cursor_redo FOREIGN KEY (next_redo_change_set_id,redo_kind)
        REFERENCES organisation_change_set(id,kind) ON DELETE RESTRICT
);

CREATE TABLE organisation_history_range_receipt (
    id UUID PRIMARY KEY,
    actor_id UUID NOT NULL,
    idempotency_key UUID NOT NULL,
    operation VARCHAR(16) NOT NULL,
    request_fingerprint VARCHAR(64) NOT NULL,
    expected_revision BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ux_history_range_actor_key UNIQUE(actor_id,idempotency_key),
    CONSTRAINT ux_history_range_id_operation UNIQUE(id,operation),
    CONSTRAINT ck_history_range_operation CHECK (operation IN ('UNDO','REDO')),
    CONSTRAINT ck_history_range_fingerprint CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT fk_history_range_revision FOREIGN KEY (expected_revision) REFERENCES organisation_change_set(revision) ON DELETE RESTRICT
);
CREATE INDEX ix_history_range_actor_created ON organisation_history_range_receipt(actor_id,created_at DESC,id);

CREATE TABLE organisation_history_range_receipt_item (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    receipt_id UUID NOT NULL,
    item_index INTEGER NOT NULL,
    operation VARCHAR(16) NOT NULL,
    target_change_set_id UUID NOT NULL,
    target_kind VARCHAR(16) GENERATED ALWAYS AS ('ORDINARY') STORED,
    status VARCHAR(16) NOT NULL,
    control_change_set_id UUID,
    resulting_revision BIGINT,
    failure_code VARCHAR(64),
    CONSTRAINT pk_history_range_item PRIMARY KEY(receipt_id,item_index),
    CONSTRAINT ux_history_range_item_id UNIQUE(id),
    CONSTRAINT ux_history_range_item_identity UNIQUE(id,receipt_id,operation,target_change_set_id),
    CONSTRAINT ux_history_range_item_target UNIQUE(receipt_id,target_change_set_id),
    CONSTRAINT ux_history_range_item_control UNIQUE(control_change_set_id),
    CONSTRAINT ck_history_range_item_index CHECK (item_index>=0 AND item_index<100),
    CONSTRAINT ck_history_range_item_result CHECK (
        (status='UNSTARTED' AND control_change_set_id IS NULL AND resulting_revision IS NULL AND failure_code IS NULL)
        OR (status='COMPLETED' AND control_change_set_id IS NOT NULL AND resulting_revision IS NOT NULL AND failure_code IS NULL)
        OR (status IN ('FAILED','STALE') AND control_change_set_id IS NULL AND resulting_revision IS NULL
            AND failure_code IS NOT NULL AND failure_code ~ '^[A-Z][A-Z0-9_]{0,63}$')),
    CONSTRAINT fk_history_range_item_receipt FOREIGN KEY(receipt_id,operation)
        REFERENCES organisation_history_range_receipt(id,operation) ON DELETE RESTRICT,
    CONSTRAINT fk_history_range_item_target FOREIGN KEY(target_change_set_id,target_kind)
        REFERENCES organisation_change_set(id,kind) ON DELETE RESTRICT,
    CONSTRAINT fk_history_range_item_control FOREIGN KEY(control_change_set_id,operation,resulting_revision,target_change_set_id)
        REFERENCES organisation_change_set(id,kind,revision,target_change_set_id) ON DELETE RESTRICT
);

-- The immutable control link commits with the organisation change, before mutable receipt reconciliation.
ALTER TABLE organisation_change_set ADD COLUMN range_receipt_item_id UUID;
ALTER TABLE organisation_change_set ADD CONSTRAINT ux_history_range_control_item UNIQUE(range_receipt_item_id);
ALTER TABLE organisation_change_set ADD CONSTRAINT ck_history_range_control_item CHECK
    (range_receipt_item_id IS NULL OR (kind IN ('UNDO','REDO') AND receipt_id IS NOT NULL));
ALTER TABLE organisation_change_set ADD CONSTRAINT fk_history_range_control_item FOREIGN KEY
    (range_receipt_item_id,receipt_id,kind,target_change_set_id)
    REFERENCES organisation_history_range_receipt_item(id,receipt_id,operation,target_change_set_id) ON DELETE RESTRICT;

-- Persistence-only version floors prevent a restored stable UUID from reusing an old ETag.
-- Deletion triggers cover ordinary JPA deletes, control deletes, and FK cascades atomically.
CREATE TABLE organisation_history_entity_version (
    entity_type VARCHAR(64) NOT NULL CHECK (entity_type IN ('app_user','org_position','person_profile',
        'profile_field_definition','profile_field_option','person_custom_field_value','person_field_visibility')),
    entity_id UUID NOT NULL,
    deleted_version BIGINT NOT NULL CHECK (deleted_version>=0),
    PRIMARY KEY(entity_type,entity_id)
);
CREATE FUNCTION retain_history_entity_version() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO organisation_history_entity_version(entity_type,entity_id,deleted_version)
        VALUES(TG_TABLE_NAME,coalesce(to_jsonb(OLD)->>'id',to_jsonb(OLD)->>'person_id')::uuid,OLD.row_version)
        ON CONFLICT(entity_type,entity_id) DO UPDATE
        SET deleted_version=greatest(organisation_history_entity_version.deleted_version,excluded.deleted_version);
    RETURN OLD;
END;
$$;
CREATE TRIGGER retain_user_version BEFORE DELETE ON app_user FOR EACH ROW EXECUTE FUNCTION retain_history_entity_version();
CREATE TRIGGER retain_position_version BEFORE DELETE ON org_position FOR EACH ROW EXECUTE FUNCTION retain_history_entity_version();
CREATE TRIGGER retain_profile_version BEFORE DELETE ON person_profile FOR EACH ROW EXECUTE FUNCTION retain_history_entity_version();
CREATE TRIGGER retain_definition_version BEFORE DELETE ON profile_field_definition FOR EACH ROW EXECUTE FUNCTION retain_history_entity_version();
CREATE TRIGGER retain_option_version BEFORE DELETE ON profile_field_option FOR EACH ROW EXECUTE FUNCTION retain_history_entity_version();
CREATE TRIGGER retain_custom_value_version BEFORE DELETE ON person_custom_field_value FOR EACH ROW EXECUTE FUNCTION retain_history_entity_version();
CREATE TRIGGER retain_visibility_version BEFORE DELETE ON person_field_visibility FOR EACH ROW EXECUTE FUNCTION retain_history_entity_version();

CREATE FUNCTION initialise_history_entity_version() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE previous_version BIGINT;
BEGIN
    SELECT deleted_version INTO previous_version FROM organisation_history_entity_version
        WHERE entity_type=TG_TABLE_NAME AND entity_id=coalesce(to_jsonb(NEW)->>'id',to_jsonb(NEW)->>'person_id')::uuid;
    IF previous_version IS NOT NULL THEN
        -- An absent standard profile has a readable virtual version at floor+1.
        NEW.row_version=greatest(NEW.row_version,previous_version+CASE WHEN TG_TABLE_NAME='person_profile' THEN 2 ELSE 1 END);
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER initialise_user_version BEFORE INSERT ON app_user FOR EACH ROW EXECUTE FUNCTION initialise_history_entity_version();
CREATE TRIGGER initialise_position_version BEFORE INSERT ON org_position FOR EACH ROW EXECUTE FUNCTION initialise_history_entity_version();
CREATE TRIGGER initialise_profile_version BEFORE INSERT ON person_profile FOR EACH ROW EXECUTE FUNCTION initialise_history_entity_version();
CREATE TRIGGER initialise_definition_version BEFORE INSERT ON profile_field_definition FOR EACH ROW EXECUTE FUNCTION initialise_history_entity_version();
CREATE TRIGGER initialise_option_version BEFORE INSERT ON profile_field_option FOR EACH ROW EXECUTE FUNCTION initialise_history_entity_version();
CREATE TRIGGER initialise_custom_value_version BEFORE INSERT ON person_custom_field_value FOR EACH ROW EXECUTE FUNCTION initialise_history_entity_version();
CREATE TRIGGER initialise_visibility_version BEFORE INSERT ON person_field_visibility FOR EACH ROW EXECUTE FUNCTION initialise_history_entity_version();
