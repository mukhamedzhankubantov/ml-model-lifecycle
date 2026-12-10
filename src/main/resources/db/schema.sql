CREATE TABLE IF NOT EXISTS ml_model (
  id            uuid PRIMARY KEY,
  business_key  text NOT NULL UNIQUE,
  status        text NOT NULL,
  name          text NOT NULL,
  created_at    timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ml_model_status_known
    CHECK (status IN ('DRAFT', 'EVALUATED', 'PRODUCTION', 'REJECTED'))
);

ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS description   text NOT NULL DEFAULT '';
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS algorithm     text;
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS framework     text;
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS model_version text NOT NULL DEFAULT '1.0.0';
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS owner         text;
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS accuracy      double precision CHECK (accuracy >= 0 AND accuracy <= 1);
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS updated_at    timestamptz NOT NULL DEFAULT now();
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS precision_score double precision CHECK (precision_score >= 0 AND precision_score <= 1);
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS recall_score    double precision CHECK (recall_score >= 0 AND recall_score <= 1);
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS f1_score        double precision CHECK (f1_score >= 0 AND f1_score <= 1);
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS latency_ms      double precision CHECK (latency_ms >= 0);
ALTER TABLE ml_model ADD COLUMN IF NOT EXISTS decision_note   text;

CREATE INDEX IF NOT EXISTS ml_model_created_at ON ml_model (created_at DESC);
CREATE INDEX IF NOT EXISTS ml_model_status ON ml_model (status);

CREATE TABLE IF NOT EXISTS model_event (
  id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  model_id     uuid NOT NULL REFERENCES ml_model (id) ON DELETE CASCADE,
  event_type   text NOT NULL,
  from_status  text,
  to_status    text NOT NULL,
  actor        text NOT NULL,
  accuracy     double precision,
  note         text,
  created_at   timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT model_event_type_known
    CHECK (event_type IN ('REGISTERED', 'EVALUATED', 'PROMOTED', 'REJECTED'))
);

ALTER TABLE model_event ADD COLUMN IF NOT EXISTS note text;
ALTER TABLE model_event DROP CONSTRAINT IF EXISTS model_event_type_known;
ALTER TABLE model_event ADD CONSTRAINT model_event_type_known
  CHECK (event_type IN ('REGISTERED', 'EVALUATED', 'PROMOTED', 'REJECTED'));

CREATE INDEX IF NOT EXISTS model_event_by_model ON model_event (model_id, created_at, id);

CREATE TABLE IF NOT EXISTS catalog_model (
  hf_id          text PRIMARY KEY,
  author         text NOT NULL,
  name           text NOT NULL,
  task           text,
  library        text,
  license        text,
  downloads      bigint NOT NULL DEFAULT 0,
  likes          integer NOT NULL DEFAULT 0,
  parameters     bigint,
  gated          boolean NOT NULL DEFAULT false,
  tags           text NOT NULL DEFAULT '',
  created_at     timestamptz,
  last_modified  timestamptz
);

CREATE INDEX IF NOT EXISTS catalog_model_downloads ON catalog_model (downloads DESC);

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
