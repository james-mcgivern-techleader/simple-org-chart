CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    full_name VARCHAR(200) NOT NULL,
    email VARCHAR(320) NOT NULL,
    manager_id UUID,
    team_id UUID,
    job_role VARCHAR(200)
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
