ALTER TABLE users ALTER COLUMN role_id DROP NOT NULL, ALTER COLUMN unit_id DROP NOT NULL;
ALTER TABLE users ADD COLUMN principal_kind text NOT NULL DEFAULT 'ORDINARY',
  ADD COLUMN temporary_credential_used_at timestamptz;
DO $$
BEGIN
  IF (SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE r.role_key='SUPER_USER') > 1 THEN
    RAISE EXCEPTION 'V4 requires at most one legacy SUPER_USER account. Resolve ambiguous accounts before migrating.';
  END IF;
  IF EXISTS (SELECT 1 FROM users u JOIN roles r ON r.id=u.role_id
             WHERE r.role_key='SUPER_USER' AND u.account_status<>'ACTIVE') THEN
    RAISE EXCEPTION 'V4 cannot activate a disabled legacy SUPER_USER. Resolve its status before migrating.';
  END IF;
END;
$$;
UPDATE users SET principal_kind='SUPER_USER', role_id=NULL, unit_id=NULL
WHERE role_id IN (SELECT id FROM roles WHERE role_key='SUPER_USER');
ALTER TABLE users DROP CONSTRAINT users_account_status_check;
ALTER TABLE users ADD CHECK (account_status IN ('ACTIVE','DISABLED','SUSPENDED')),
  ADD CHECK ((principal_kind='ORDINARY' AND role_id IS NOT NULL AND unit_id IS NOT NULL)
    OR (principal_kind='SUPER_USER' AND role_id IS NULL AND unit_id IS NULL AND account_status='ACTIVE'));
CREATE UNIQUE INDEX users_single_system_principal ON users(principal_kind) WHERE principal_kind='SUPER_USER';
ALTER TABLE roles ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK(version>=0);
ALTER TABLE organizational_units ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK(version>=0);

ALTER TABLE permissions ADD COLUMN ordinary_capability boolean NOT NULL DEFAULT false;
INSERT INTO permissions(id, permission_key, ordinary_capability)
SELECT gen_random_uuid(), key, true FROM unnest(ARRAY[
  'audit.read',
  'letter.acknowledge',
  'letter.approve',
  'letter.create',
  'letter.delete_draft',
  'letter.edit',
  'letter.read',
  'letter.reject',
  'letter.resubmit',
  'letter.submit',
  'letter.verify',
  'unit.manage',
  'unit.read',
  'user.create',
  'user.credentials_reset',
  'user.disable',
  'user.emergency_suspend',
  'user.enable',
  'user.permission_override',
  'user.profile_edit',
  'user.read',
  'user.role_change',
  'user.transfer',
  'workflow.admission_manage',
  'workflow.create',
  'workflow.edit_draft',
  'workflow.execution_inspect',
  'workflow.publish',
  'workflow.read_config',
  'workflow.retire',
  'workflow.staffing_manage',
  'workflow.suspend_resume',
  'workflow.validate'
]) AS key
ON CONFLICT (permission_key) DO UPDATE SET ordinary_capability=true;

CREATE TABLE user_permission_overrides (
  user_id uuid REFERENCES users, permission_id uuid REFERENCES permissions,
  effect text NOT NULL CHECK(effect IN ('ALLOW','DENY')), PRIMARY KEY(user_id,permission_id));
CREATE TABLE role_operation_targets (
  role_id uuid REFERENCES roles, operation_key text CHECK(operation_key IN ('user.create.destination', 'user.role_change.target', 'user.role_change.destination', 'user.read', 'user.profile_edit', 'user.transfer', 'user.permission_override', 'user.credentials_reset', 'user.disable', 'user.enable', 'user.emergency_suspend')),
  target_role_id uuid REFERENCES roles, PRIMARY KEY(role_id,operation_key,target_role_id));
CREATE TABLE user_operation_target_overrides (
  user_id uuid REFERENCES users, operation_key text CHECK(operation_key IN ('user.create.destination', 'user.role_change.target', 'user.role_change.destination', 'user.read', 'user.profile_edit', 'user.transfer', 'user.permission_override', 'user.credentials_reset', 'user.disable', 'user.enable', 'user.emergency_suspend')),
  target_role_id uuid REFERENCES roles, effect text NOT NULL CHECK(effect IN ('ALLOW','DENY')),
  PRIMARY KEY(user_id,operation_key,target_role_id));
CREATE TABLE role_delegable_permissions (
  role_id uuid REFERENCES roles, permission_id uuid REFERENCES permissions, PRIMARY KEY(role_id,permission_id));
CREATE TABLE user_delegable_permission_overrides (
  user_id uuid REFERENCES users, permission_id uuid REFERENCES permissions,
  effect text NOT NULL CHECK(effect IN ('ALLOW','DENY')), PRIMARY KEY(user_id,permission_id));

CREATE TABLE user_unit_scopes (
  user_id uuid PRIMARY KEY REFERENCES users,
  mode text NOT NULL CHECK(mode IN ('OWN_UNIT','OWN_AND_SELECTED','ALL_UNITS')), UNIQUE(user_id,mode));
CREATE TABLE user_unit_scope_units (
  user_id uuid, unit_id uuid REFERENCES organizational_units,
  mode text NOT NULL DEFAULT 'OWN_AND_SELECTED' CHECK(mode='OWN_AND_SELECTED'),
  FOREIGN KEY(user_id,mode) REFERENCES user_unit_scopes(user_id,mode) ON DELETE CASCADE,
  PRIMARY KEY(user_id,unit_id));
CREATE TABLE user_workflow_scopes (
  user_id uuid PRIMARY KEY REFERENCES users,
  mode text NOT NULL CHECK(mode IN ('SELECTED_WORKFLOWS','ALL_WORKFLOWS')), UNIQUE(user_id,mode));
CREATE TABLE user_workflow_scope_items (
  user_id uuid, workflow_id uuid REFERENCES workflows,
  mode text NOT NULL DEFAULT 'SELECTED_WORKFLOWS' CHECK(mode='SELECTED_WORKFLOWS'),
  FOREIGN KEY(user_id,mode) REFERENCES user_workflow_scopes(user_id,mode) ON DELETE CASCADE,
  PRIMARY KEY(user_id,workflow_id));

CREATE TABLE organization_settings (
  id integer PRIMARY KEY CHECK(id=1),
  setup_state text NOT NULL CHECK(setup_state IN ('INITIALIZING','ACTIVE','RESETTING','RESET_FAILED')),
  organization_name text, demo_designation boolean NOT NULL DEFAULT false,
  version bigint NOT NULL DEFAULT 0 CHECK(version>=0),
  policy_revision bigint NOT NULL DEFAULT 0 CHECK(policy_revision>=0), finalized_at timestamptz);
INSERT INTO organization_settings(id,setup_state) VALUES (1,'INITIALIZING');
CREATE TABLE reason_policy_overrides (
  operation_key text PRIMARY KEY CHECK(operation_key IN (
    'letter.reject',
    'user.role_change',
    'user.transfer',
    'user.disable',
    'user.credentials_reset',
    'user.permission_override',
    'workflow.staffing_manage',
    'workflow.suspend_resume',
    'workflow.retire',
    'workflow.admission_manage',
    'system.role.permissions',
    'system.delegation.update',
    'system.scope.update',
    'system.factory_reset',
    'system.workflow.terminate',
    'letter.verify',
    'letter.approve',
    'workflow.publish',
    'user.enable',
    'user.emergency_suspend',
    'system.role.update',
    'system.policy.update',
    'system.profile_field.update',
    'letter.submit',
    'letter.acknowledge',
    'workflow.edit_draft',
    'system.setup.finalize')),
  mode text NOT NULL CHECK(mode IN ('REQUIRED','OPTIONAL','OFF')));
CREATE TABLE account_security_impacts (
  user_id uuid REFERENCES users, account_version bigint CHECK(account_version>=0),
  created_at timestamptz NOT NULL DEFAULT now(), PRIMARY KEY(user_id,account_version));

CREATE VIEW live_accounts AS
SELECT u.id,u.credential_version,u.must_change_password
FROM users u LEFT JOIN roles r ON r.id=u.role_id
LEFT JOIN organizational_units o ON o.id=u.unit_id
JOIN organization_settings s ON s.id=1
WHERE u.account_status='ACTIVE' AND (u.principal_kind='SUPER_USER' OR
  (s.setup_state='ACTIVE' AND r.active AND o.active AND r.role_key<>'SUPER_USER'));

CREATE VIEW effective_capabilities AS
SELECT u.id AS user_id,p.permission_key
FROM users u CROSS JOIN permissions p
LEFT JOIN role_grants g ON g.role_id=u.role_id AND g.permission_id=p.id
LEFT JOIN user_permission_overrides x ON x.user_id=u.id AND x.permission_id=p.id
WHERE u.principal_kind='ORDINARY' AND p.ordinary_capability
  AND COALESCE(x.effect,CASE WHEN g.role_id IS NOT NULL THEN 'ALLOW' END)='ALLOW';

ALTER TABLE refresh_sessions ADD COLUMN credential_version integer
  CHECK(credential_version>=0);
UPDATE refresh_sessions s SET credential_version=u.credential_version,
  revoked_at=COALESCE(s.revoked_at,now()),
  revocation_reason=COALESCE(s.revocation_reason,'IDENTITY_UPGRADE')
FROM users u WHERE u.id=s.user_id;
ALTER TABLE refresh_sessions ALTER COLUMN credential_version SET NOT NULL;

-- Legacy definitions are retained for reconciliation outside this admission model.
ALTER TABLE workflows ADD COLUMN legacy_admission_blocked boolean NOT NULL DEFAULT true;
