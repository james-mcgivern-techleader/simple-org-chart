CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    full_name VARCHAR(200) NOT NULL,
    email VARCHAR(320) NOT NULL,
    manager_id UUID,
    team_id UUID,
    role VARCHAR(200) NOT NULL
);

CREATE UNIQUE INDEX ux_app_user_email_lower ON app_user (LOWER(email));
