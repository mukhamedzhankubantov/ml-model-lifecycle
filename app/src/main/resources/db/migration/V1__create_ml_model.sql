-- The tracked item: one ML model that moves DRAFT -> EVALUATED -> PRODUCTION.
-- Written by hand. Hibernate only validates it (ddl-auto: validate).
-- A change after this has run is V2, never an edit of this file.
CREATE TABLE ml_model (
    id            uuid             PRIMARY KEY,
    business_key  text             NOT NULL,
    name          text             NOT NULL,
    status        text             NOT NULL,
    accuracy      double precision,
    created_at    timestamptz      NOT NULL DEFAULT now(),
    updated_at    timestamptz      NOT NULL DEFAULT now(),
    CONSTRAINT ml_model_business_key_unique UNIQUE (business_key),
    CONSTRAINT ml_model_status_known CHECK (status IN ('DRAFT', 'EVALUATED', 'PRODUCTION')),
    CONSTRAINT ml_model_accuracy_range CHECK (accuracy IS NULL OR (accuracy >= 0 AND accuracy <= 1))
);
