CREATE TABLE IF NOT EXISTS ml_model (
  id            uuid PRIMARY KEY,
  business_key  text NOT NULL UNIQUE,
  status        text NOT NULL,
  name          text NOT NULL,
  created_at    timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ml_model_status_known
    CHECK (status IN ('DRAFT', 'EVALUATED', 'PRODUCTION', 'REJECTED'))
);

CREATE TABLE IF NOT EXISTS app_user (
  id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  username       text NOT NULL,
  password_hash  text NOT NULL,
  role           text NOT NULL,
  created_at     timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT app_user_role_known CHECK (role IN ('ADMIN', 'USER'))
);

CREATE UNIQUE INDEX IF NOT EXISTS app_user_username_unique ON app_user (lower(username));

CREATE UNIQUE INDEX IF NOT EXISTS app_user_single_admin ON app_user (role) WHERE role = 'ADMIN';
