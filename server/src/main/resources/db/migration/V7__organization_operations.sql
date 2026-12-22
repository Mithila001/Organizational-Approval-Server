-- Technical maintenance evidence survives deletion of organization business data.
CREATE TABLE system_reset_operations (
  id uuid PRIMARY KEY,
  actor_id uuid NOT NULL REFERENCES users,
  organization_version bigint NOT NULL,
  environment text NOT NULL CHECK (environment IN ('dev','demo','prod')),
  organization_name text,
  reason text CHECK (length(reason) <= 1000),
  media_root_fingerprint text NOT NULL CHECK (media_root_fingerprint ~ '^[0-9a-f]{64}$'),
  state text NOT NULL CHECK (state IN ('RESETTING','RESET_FAILED','COMPLETED')),
  database_cleared boolean NOT NULL DEFAULT false,
  lease_id uuid,
  lease_expires_at timestamptz,
  failure_code text,
  started_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  completed_at timestamptz,
  CHECK ((state='COMPLETED') = (completed_at IS NOT NULL)),
  CHECK (state<>'COMPLETED' OR database_cleared)
);
CREATE UNIQUE INDEX single_incomplete_reset ON system_reset_operations ((true)) WHERE state<>'COMPLETED';

CREATE TABLE system_reset_authorizations (
  token_hash text PRIMARY KEY CHECK (token_hash ~ '^[0-9a-f]{64}$'),
  actor_id uuid NOT NULL REFERENCES users,
  session_hash text NOT NULL CHECK (session_hash ~ '^[0-9a-f]{64}$'),
  credential_version integer NOT NULL,
  organization_version bigint NOT NULL,
  purpose text NOT NULL CHECK (purpose IN ('RESET','RESUME')),
  operation_id uuid REFERENCES system_reset_operations,
  confirmation text NOT NULL,
  expires_at timestamptz NOT NULL,
  consumed_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  CHECK ((purpose='RESUME') = (operation_id IS NOT NULL)),
  CHECK (expires_at>created_at)
);
CREATE INDEX reset_authorizations_expiry ON system_reset_authorizations(expires_at);

CREATE TABLE system_reset_events (
  id uuid PRIMARY KEY,
  operation_id uuid NOT NULL REFERENCES system_reset_operations,
  event_key text NOT NULL,
  reason text CHECK (length(reason) <= 1000),
  occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE development_initializations (
  id integer PRIMARY KEY CHECK (id=1),
  config_hash text NOT NULL CHECK (config_hash ~ '^[0-9a-f]{64}$'),
  completed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
