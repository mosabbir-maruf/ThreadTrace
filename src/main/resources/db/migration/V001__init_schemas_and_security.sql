CREATE SCHEMA IF NOT EXISTS app;
CREATE SCHEMA IF NOT EXISTS batch;

REVOKE CREATE ON SCHEMA public FROM PUBLIC;

CREATE TABLE app.brands (
    id uuid PRIMARY KEY,
    code varchar(50) NOT NULL UNIQUE,
    legal_name text NOT NULL,
    status varchar(30) NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE TABLE app.app_users (
    id uuid PRIMARY KEY,
    username varchar(254) NOT NULL,
    password_hash text NOT NULL,
    display_name text NOT NULL,
    enabled boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

CREATE UNIQUE INDEX uq_app_users_username_ci
    ON app.app_users (lower(username));

CREATE TABLE app.user_brand_memberships (
    user_id uuid NOT NULL REFERENCES app.app_users (id),
    brand_id uuid NOT NULL REFERENCES app.brands (id),
    role_code varchar(40) NOT NULL,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (user_id, brand_id, role_code)
);

CREATE INDEX ix_user_brand_memberships_brand
    ON app.user_brand_memberships (brand_id, user_id);
