ALTER TABLE workflow_versions
  ALTER COLUMN activated_at DROP NOT NULL,
  ADD COLUMN definition_format text NOT NULL DEFAULT 'LEGACY' CHECK (definition_format IN ('LEGACY', 'DAG')),
  ADD COLUMN lifecycle text CHECK (lifecycle IN ('DRAFT', 'PUBLISHED', 'RETIRED', 'TERMINATED')),
  ADD COLUMN suspended_at timestamptz,
  ADD COLUMN history_policy text NOT NULL DEFAULT 'PARTICIPANT_REVISIONS'
    CHECK (history_policy IN ('PARTICIPANT_REVISIONS', 'FULL_COMMITTED_HISTORY')),
  ADD COLUMN resubmission_policy text NOT NULL DEFAULT 'CURRENT'
    CHECK (resubmission_policy IN ('CURRENT', 'SOURCE')),
  ADD COLUMN source_admission boolean NOT NULL DEFAULT false,
  ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
  ADD CONSTRAINT workflow_version_format CHECK (
    (definition_format = 'LEGACY' AND lifecycle IS NULL AND activated_at IS NOT NULL AND NOT source_admission)
    OR (definition_format = 'DAG' AND lifecycle IS NOT NULL
        AND (lifecycle <> 'DRAFT' OR activated_at IS NULL)
        AND (lifecycle <> 'PUBLISHED' OR activated_at IS NOT NULL)
        AND (NOT source_admission OR lifecycle = 'PUBLISHED'))),
  ADD UNIQUE (id, workflow_id, definition_format),
  ADD UNIQUE (id, definition_format);

DROP INDEX workflow_one_current;
CREATE UNIQUE INDEX workflow_one_legacy_current ON workflow_versions (workflow_id)
  WHERE definition_format = 'LEGACY' AND ended_at IS NULL;

ALTER TABLE workflows
  ADD COLUMN current_version_id uuid,
  ADD COLUMN suspended_at timestamptz,
  ADD COLUMN terminated_at timestamptz,
  ADD COLUMN current_definition_format text GENERATED ALWAYS AS ('DAG'::text) STORED,
  ADD FOREIGN KEY (current_version_id, id, current_definition_format)
    REFERENCES workflow_versions (id, workflow_id, definition_format);

ALTER TABLE workflow_changes
  ADD COLUMN version_id uuid,
  ADD FOREIGN KEY (version_id, workflow_id) REFERENCES workflow_versions (id, workflow_id);

CREATE TABLE workflow_checkpoints (
  id uuid PRIMARY KEY,
  version_id uuid NOT NULL,
  definition_format text GENERATED ALWAYS AS ('DAG'::text) STORED,
  client_key text NOT NULL CHECK (trim(client_key) <> ''),
  label text NOT NULL CHECK (trim(label) <> ''),
  checkpoint_type text NOT NULL
    CHECK (checkpoint_type IN ('ENTRY', 'HUMAN', 'PASSIVE_DELIVERY', 'WORKFLOW_NOTIFICATION', 'END')),
  required_role_id uuid REFERENCES roles,
  editing_enabled boolean NOT NULL DEFAULT false,
  reference_mode text CHECK (reference_mode IN ('SNAPSHOT', 'LIVE')),
  acknowledgement_mode text CHECK (acknowledgement_mode IN ('INFORMATIONAL', 'PERSONAL')),
  recipient_selector jsonb,
  recipient_limit integer NOT NULL DEFAULT 0 CHECK (recipient_limit BETWEEN 0 AND 100),
  FOREIGN KEY (version_id, definition_format) REFERENCES workflow_versions (id, definition_format),
  UNIQUE (id, version_id),
  UNIQUE (id, version_id, checkpoint_type),
  UNIQUE (version_id, client_key),
  CHECK ((required_role_id IS NOT NULL) = (checkpoint_type IN ('ENTRY', 'HUMAN', 'PASSIVE_DELIVERY'))),
  CHECK (NOT editing_enabled OR checkpoint_type = 'HUMAN'),
  CHECK (reference_mode IS NULL OR checkpoint_type IN ('PASSIVE_DELIVERY', 'WORKFLOW_NOTIFICATION')),
  CHECK ((acknowledgement_mode IS NOT NULL) = (checkpoint_type IN ('PASSIVE_DELIVERY', 'WORKFLOW_NOTIFICATION'))),
  CHECK ((recipient_selector IS NOT NULL) = (checkpoint_type = 'WORKFLOW_NOTIFICATION')),
  CHECK (recipient_selector IS NULL OR jsonb_typeof(recipient_selector) = 'object')
);

CREATE TABLE workflow_checkpoint_actions (
  checkpoint_id uuid NOT NULL,
  version_id uuid NOT NULL,
  checkpoint_type text NOT NULL,
  action_kind text NOT NULL CHECK (action_kind IN ('SUBMIT', 'VERIFY', 'APPROVE', 'REJECT')),
  signal text GENERATED ALWAYS AS (
    CASE action_kind WHEN 'SUBMIT' THEN 'SUBMITTED' WHEN 'VERIFY' THEN 'VERIFIED'
      WHEN 'APPROVE' THEN 'APPROVED' WHEN 'REJECT' THEN 'REJECTED' END
  ) STORED,
  PRIMARY KEY (checkpoint_id, action_kind),
  UNIQUE (checkpoint_id, version_id, signal),
  FOREIGN KEY (checkpoint_id, version_id, checkpoint_type)
    REFERENCES workflow_checkpoints (id, version_id, checkpoint_type),
  CHECK (checkpoint_type = 'HUMAN' OR (checkpoint_type = 'ENTRY' AND action_kind = 'SUBMIT'))
);

CREATE TABLE workflow_edges (
  id uuid PRIMARY KEY,
  version_id uuid NOT NULL,
  source_id uuid NOT NULL,
  destination_id uuid NOT NULL,
  client_key text NOT NULL CHECK (trim(client_key) <> ''),
  destination_type text NOT NULL CHECK (destination_type <> 'ENTRY'),
  FOREIGN KEY (source_id, version_id) REFERENCES workflow_checkpoints (id, version_id),
  FOREIGN KEY (destination_id, version_id, destination_type)
    REFERENCES workflow_checkpoints (id, version_id, checkpoint_type),
  UNIQUE (id, version_id, source_id, destination_id, destination_type),
  UNIQUE (version_id, source_id, destination_id),
  UNIQUE (version_id, client_key),
  CHECK (source_id <> destination_id)
);

CREATE TABLE workflow_edge_signals (
  edge_id uuid NOT NULL,
  version_id uuid NOT NULL,
  source_id uuid NOT NULL,
  destination_id uuid NOT NULL,
  destination_type text NOT NULL,
  signal text NOT NULL,
  PRIMARY KEY (edge_id, signal),
  UNIQUE (edge_id, version_id, source_id, signal, destination_type),
  FOREIGN KEY (edge_id, version_id, source_id, destination_id, destination_type)
    REFERENCES workflow_edges (id, version_id, source_id, destination_id, destination_type) ON DELETE CASCADE,
  FOREIGN KEY (source_id, version_id, signal)
    REFERENCES workflow_checkpoint_actions (checkpoint_id, version_id, signal)
);

CREATE TABLE workflow_primary_routes (
  source_id uuid NOT NULL,
  version_id uuid NOT NULL,
  signal text NOT NULL,
  edge_id uuid NOT NULL,
  destination_type text NOT NULL CHECK (destination_type IN ('HUMAN', 'END')),
  PRIMARY KEY (source_id, signal),
  FOREIGN KEY (edge_id, version_id, source_id, signal, destination_type)
    REFERENCES workflow_edge_signals (edge_id, version_id, source_id, signal, destination_type) ON DELETE CASCADE
);

CREATE TABLE workflow_staffing (
  id uuid PRIMARY KEY,
  version_id uuid NOT NULL,
  checkpoint_id uuid NOT NULL,
  checkpoint_type text NOT NULL CHECK (checkpoint_type IN ('ENTRY', 'HUMAN', 'PASSIVE_DELIVERY')),
  user_id uuid NOT NULL REFERENCES users,
  assigned_by uuid NOT NULL REFERENCES users,
  actor_snapshot jsonb NOT NULL,
  started_at timestamptz NOT NULL DEFAULT now(),
  ended_at timestamptz CHECK (ended_at >= started_at),
  ended_by uuid REFERENCES users,
  FOREIGN KEY (checkpoint_id, version_id, checkpoint_type)
    REFERENCES workflow_checkpoints (id, version_id, checkpoint_type),
  CHECK ((ended_at IS NULL) = (ended_by IS NULL))
);

CREATE UNIQUE INDEX workflow_staffing_active ON workflow_staffing (checkpoint_id, user_id)
  WHERE ended_at IS NULL;
CREATE INDEX workflow_staffing_user_active ON workflow_staffing (user_id, checkpoint_id)
  WHERE ended_at IS NULL;

ALTER TABLE letters
  ADD COLUMN workflow_id uuid REFERENCES workflows,
  ADD COLUMN creation_kind text CHECK (creation_kind IN ('HUMAN_DRAFT', 'SYSTEM_DERIVED')),
  ADD COLUMN current_revision_id uuid,
  ADD COLUMN final_outcome text CHECK (final_outcome IN ('APPROVED', 'REJECTED', 'NEUTRAL')),
  ADD COLUMN finalized_at timestamptz,
  ADD COLUMN source_letter_id uuid,
  ADD COLUMN source_revision_id uuid,
  ADD COLUMN source_relationship text CHECK (source_relationship IN ('DERIVED', 'RESUBMISSION')),
  ADD UNIQUE (id, workflow_id),
  ADD FOREIGN KEY (current_revision_id, id) REFERENCES letter_revisions (id, letter_id),
  ADD FOREIGN KEY (source_letter_id, workflow_id) REFERENCES letters (id, workflow_id),
  ADD FOREIGN KEY (source_revision_id, source_letter_id) REFERENCES letter_revisions (id, letter_id),
  ADD CHECK ((workflow_id IS NULL) = (creation_kind IS NULL)),
  ADD CHECK (workflow_id IS NULL OR rejected_source_id IS NULL),
  ADD CHECK ((source_relationship IS NULL) = (source_letter_id IS NULL)
    AND (source_letter_id IS NULL) = (source_revision_id IS NULL)
    AND (source_letter_id IS NULL OR (workflow_id IS NOT NULL AND source_letter_id <> id))),
  ADD CHECK (creation_kind IS DISTINCT FROM 'SYSTEM_DERIVED' OR source_relationship IS NOT DISTINCT FROM 'DERIVED'),
  ADD CHECK (source_relationship IS DISTINCT FROM 'DERIVED' OR creation_kind IS NOT DISTINCT FROM 'SYSTEM_DERIVED'),
  ADD CHECK ((final_outcome IS NULL) = (finalized_at IS NULL)
    AND (final_outcome IS NULL OR (workflow_id IS NOT NULL AND current_revision_id IS NOT NULL)));

ALTER TABLE letter_drafts
  ADD COLUMN resubmission_policy text CHECK (resubmission_policy IN ('CURRENT', 'SOURCE'));

CREATE TABLE execution_groups (
  id uuid PRIMARY KEY,
  workflow_id uuid NOT NULL,
  version_id uuid NOT NULL,
  definition_format text GENERATED ALWAYS AS ('DAG'::text) STORED,
  started_at timestamptz NOT NULL DEFAULT now(),
  completed_at timestamptz CHECK (completed_at >= started_at),
  terminated_at timestamptz CHECK (terminated_at >= started_at),
  instance_count integer NOT NULL DEFAULT 0 CHECK (instance_count BETWEEN 0 AND 100),
  recipient_record_count integer NOT NULL DEFAULT 0 CHECK (recipient_record_count BETWEEN 0 AND 1000),
  UNIQUE (id, version_id, workflow_id),
  FOREIGN KEY (version_id, workflow_id, definition_format)
    REFERENCES workflow_versions (id, workflow_id, definition_format),
  CHECK (num_nonnulls(completed_at, terminated_at) <= 1)
);

ALTER TABLE workflow_instances
  DROP CONSTRAINT workflow_instances_state_check,
  DROP CONSTRAINT workflow_instances_check,
  ADD COLUMN group_id uuid,
  ADD COLUMN workflow_id uuid,
  ADD COLUMN definition_format text GENERATED ALWAYS AS (
    CASE WHEN group_id IS NULL THEN 'LEGACY' ELSE 'DAG' END
  ) STORED,
  ADD UNIQUE (id, version_id, letter_id),
  ADD FOREIGN KEY (version_id, definition_format) REFERENCES workflow_versions (id, definition_format),
  ADD FOREIGN KEY (group_id, version_id, workflow_id) REFERENCES execution_groups (id, version_id, workflow_id),
  ADD FOREIGN KEY (letter_id, workflow_id) REFERENCES letters (id, workflow_id),
  ADD FOREIGN KEY (termination_change_id, workflow_id) REFERENCES workflow_changes (id, workflow_id),
  ADD CHECK ((group_id IS NULL) = (workflow_id IS NULL)),
  ADD CHECK (
    (state = 'ACTIVE' AND ended_at IS NULL AND ack_required_at_outcome IS NULL AND termination_change_id IS NULL)
    OR (group_id IS NULL AND state IN ('APPROVED', 'REJECTED') AND ended_at IS NOT NULL
        AND ack_required_at_outcome IS NOT NULL AND termination_change_id IS NULL)
    OR (group_id IS NOT NULL AND state = 'FINISHING' AND ended_at IS NULL
        AND ack_required_at_outcome IS NULL AND termination_change_id IS NULL)
    OR (group_id IS NOT NULL AND state = 'COMPLETED' AND ended_at IS NOT NULL
        AND ack_required_at_outcome IS NULL AND termination_change_id IS NULL)
    OR (state = 'TERMINATED' AND ended_at IS NOT NULL
        AND ack_required_at_outcome IS NULL AND termination_change_id IS NOT NULL));

CREATE INDEX workflow_instances_active_group ON workflow_instances (group_id, id) WHERE state IN ('ACTIVE','FINISHING');

CREATE TABLE workflow_tasks (
  id uuid PRIMARY KEY,
  instance_id uuid NOT NULL,
  version_id uuid NOT NULL,
  letter_id uuid NOT NULL,
  checkpoint_id uuid NOT NULL,
  checkpoint_type text NOT NULL CHECK (checkpoint_type IN ('ENTRY', 'HUMAN')),
  input_revision_id uuid NOT NULL,
  state text NOT NULL CHECK (state IN ('PENDING', 'COMPLETED', 'TERMINATED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  resolved_at timestamptz CHECK (resolved_at >= created_at),
  version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
  FOREIGN KEY (instance_id, version_id, letter_id) REFERENCES workflow_instances (id, version_id, letter_id),
  FOREIGN KEY (checkpoint_id, version_id, checkpoint_type)
    REFERENCES workflow_checkpoints (id, version_id, checkpoint_type),
  FOREIGN KEY (input_revision_id, letter_id) REFERENCES letter_revisions (id, letter_id),
  UNIQUE (id, instance_id, version_id, letter_id),
  CHECK ((state = 'PENDING') = (resolved_at IS NULL))
);

CREATE UNIQUE INDEX workflow_tasks_pending_instance ON workflow_tasks (instance_id) WHERE state = 'PENDING';
CREATE INDEX workflow_tasks_pending_checkpoint ON workflow_tasks (version_id, checkpoint_id) WHERE state = 'PENDING';

ALTER TABLE review_actions
  ALTER COLUMN step_id DROP NOT NULL,
  DROP CONSTRAINT review_actions_check,
  ADD COLUMN task_id uuid UNIQUE,
  ADD COLUMN version_id uuid,
  ADD UNIQUE (id, version_id, letter_id, revision_id),
  ADD FOREIGN KEY (task_id, instance_id, version_id, letter_id)
    REFERENCES workflow_tasks (id, instance_id, version_id, letter_id),
  ADD CHECK (num_nonnulls(step_id, task_id) = 1 AND (task_id IS NULL) = (version_id IS NULL)),
  ADD CHECK (
    (task_id IS NULL AND (action_kind <> 'REJECT' OR (reason IS NOT NULL AND trim(reason) <> '')))
    OR (task_id IS NOT NULL AND action_kind <> 'AUTO_APPROVE'));

CREATE TABLE letter_participation (
  task_id uuid PRIMARY KEY,
  instance_id uuid NOT NULL,
  version_id uuid NOT NULL,
  letter_id uuid NOT NULL,
  user_id uuid NOT NULL REFERENCES users,
  received_revision_id uuid NOT NULL,
  committed_revision_id uuid NOT NULL,
  FOREIGN KEY (task_id, instance_id, version_id, letter_id)
    REFERENCES workflow_tasks (id, instance_id, version_id, letter_id),
  FOREIGN KEY (received_revision_id, letter_id) REFERENCES letter_revisions (id, letter_id),
  FOREIGN KEY (committed_revision_id, letter_id) REFERENCES letter_revisions (id, letter_id)
);

CREATE INDEX letter_participation_user ON letter_participation (user_id, letter_id);

CREATE TABLE workflow_dispatches (
  id uuid PRIMARY KEY,
  action_id uuid NOT NULL,
  version_id uuid NOT NULL,
  letter_id uuid NOT NULL,
  source_revision_id uuid NOT NULL,
  destination_id uuid NOT NULL,
  destination_type text NOT NULL CHECK (destination_type <> 'ENTRY'),
  state text NOT NULL CHECK (state IN ('PENDING', 'COMPLETED', 'CANCELED')),
  source_status text NOT NULL CHECK (source_status IN ('ACTIVE', 'APPROVED', 'REJECTED', 'NEUTRAL')),
  created_at timestamptz NOT NULL DEFAULT now(),
  resolved_at timestamptz CHECK (resolved_at >= created_at),
  next_attempt_at timestamptz NOT NULL DEFAULT now(),
  attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
  diagnostic text,
  FOREIGN KEY (action_id, version_id, letter_id, source_revision_id)
    REFERENCES review_actions (id, version_id, letter_id, revision_id),
  FOREIGN KEY (destination_id, version_id, destination_type)
    REFERENCES workflow_checkpoints (id, version_id, checkpoint_type),
  UNIQUE (action_id, destination_id),
  UNIQUE (id, destination_type),
  CHECK ((state = 'PENDING') = (resolved_at IS NULL))
);

CREATE INDEX workflow_dispatches_pending ON workflow_dispatches (next_attempt_at, id) WHERE state = 'PENDING';

CREATE TABLE workflow_deliveries (
  dispatch_id uuid PRIMARY KEY,
  destination_type text NOT NULL CHECK (destination_type IN ('PASSIVE_DELIVERY', 'WORKFLOW_NOTIFICATION')),
  reference_mode text CHECK (reference_mode IN ('SNAPSHOT', 'LIVE')),
  acknowledgement_mode text NOT NULL CHECK (acknowledgement_mode IN ('INFORMATIONAL', 'PERSONAL')),
  delivered_at timestamptz NOT NULL DEFAULT now(),
  selector_context jsonb NOT NULL,
  FOREIGN KEY (dispatch_id, destination_type) REFERENCES workflow_dispatches (id, destination_type),


  UNIQUE (dispatch_id, acknowledgement_mode)
);

CREATE TABLE workflow_delivery_recipients (
  dispatch_id uuid NOT NULL,
  user_id uuid NOT NULL REFERENCES users,
  outcome text NOT NULL CHECK (outcome IN ('DELIVERED', 'SKIPPED')),
  skip_code text,
  PRIMARY KEY (dispatch_id, user_id),
  UNIQUE (dispatch_id, user_id, outcome),
  FOREIGN KEY (dispatch_id) REFERENCES workflow_deliveries (dispatch_id),
  CHECK ((outcome = 'SKIPPED') = (skip_code IS NOT NULL))
);

CREATE INDEX workflow_delivery_recipients_user ON workflow_delivery_recipients (user_id, dispatch_id);

CREATE TABLE workflow_personal_acknowledgements (
  id uuid NOT NULL UNIQUE,
  dispatch_id uuid NOT NULL,
  user_id uuid NOT NULL,
  outcome text GENERATED ALWAYS AS ('DELIVERED'::text) STORED,
  acknowledgement_mode text GENERATED ALWAYS AS ('PERSONAL'::text) STORED,
  acknowledged_at timestamptz,
  PRIMARY KEY (dispatch_id, user_id),
  FOREIGN KEY (dispatch_id, user_id, outcome)
    REFERENCES workflow_delivery_recipients (dispatch_id, user_id, outcome),
  FOREIGN KEY (dispatch_id, acknowledgement_mode)
    REFERENCES workflow_deliveries (dispatch_id, acknowledgement_mode)
);

CREATE INDEX workflow_personal_acknowledgements_user
  ON workflow_personal_acknowledgements (user_id, acknowledged_at, dispatch_id);

ALTER TABLE media_files
  ADD COLUMN upload_task_id uuid,
  ADD COLUMN expected_revision_id uuid,
  ADD COLUMN upload_task_version_id uuid,
  ADD COLUMN upload_instance_id uuid,
  ADD FOREIGN KEY (upload_task_id, upload_instance_id, upload_task_version_id, upload_letter_id)
    REFERENCES workflow_tasks (id, instance_id, version_id, letter_id),
  ADD FOREIGN KEY (expected_revision_id, upload_letter_id) REFERENCES letter_revisions (id, letter_id),
  ADD CHECK (num_nonnulls(upload_task_id, expected_revision_id, upload_task_version_id, upload_instance_id) IN (0, 4)
    AND (upload_task_id IS NULL OR upload_letter_id IS NOT NULL));

ALTER TABLE account_security_impacts
  ADD COLUMN coverage_checked_at timestamptz,
  ADD COLUMN uncovered_checkpoint_ids uuid[] NOT NULL DEFAULT '{}';
