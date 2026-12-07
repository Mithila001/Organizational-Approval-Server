DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM roles
    WHERE lower(role_key) !~ '^[a-z][a-z0-9_]{0,99}$'
  ) THEN
    RAISE EXCEPTION 'V12 cannot normalize invalid role keys; correct the invalid keys before upgrading.';
  END IF;
  IF EXISTS (
    SELECT lower(role_key) FROM roles GROUP BY lower(role_key) HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION 'V12 cannot normalize colliding role keys; resolve case-fold collisions before upgrading.';
  END IF;
END $$;

UPDATE roles SET role_key=lower(role_key);
ALTER TABLE roles ADD CONSTRAINT roles_role_key_format
  CHECK (role_key ~ '^[a-z][a-z0-9_]{0,99}$');

CREATE OR REPLACE VIEW live_accounts AS
SELECT u.id,u.credential_version,u.must_change_password
FROM users u LEFT JOIN roles r ON r.id=u.role_id
LEFT JOIN organizational_units o ON o.id=u.unit_id
JOIN organization_settings s ON s.id=1
WHERE u.account_status='ACTIVE' AND (u.principal_kind='SUPER_USER' OR
  (s.setup_state='ACTIVE' AND r.active AND o.active AND r.role_key<>'super_user'));
