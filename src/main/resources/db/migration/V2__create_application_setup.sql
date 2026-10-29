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

INSERT INTO application_setup (id, owner_user_id, step)
SELECT 1, administrator.user_id, 'COMPLETE'
FROM (
    SELECT user_id
    FROM app_user_role
    WHERE role = 'ADMIN'
    ORDER BY user_id
    LIMIT 1
) administrator;

INSERT INTO application_setup (id, step)
VALUES (1, 'UNCLAIMED')
ON CONFLICT (id) DO NOTHING;
