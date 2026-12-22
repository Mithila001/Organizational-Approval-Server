-- A draft can contain an unstaffed checkpoint with no chosen role.
-- Publication still validates every staffed checkpoint and operational coverage.
DO $$
DECLARE constraint_name text;
BEGIN
  SELECT conname INTO STRICT constraint_name
  FROM pg_constraint
  WHERE conrelid = 'workflow_checkpoints'::regclass AND contype = 'c'
    AND pg_get_constraintdef(oid) LIKE '%required_role_id IS NOT NULL%'
    AND pg_get_constraintdef(oid) LIKE '%checkpoint_type%';
  EXECUTE format('ALTER TABLE workflow_checkpoints DROP CONSTRAINT %I', constraint_name);
END $$;
ALTER TABLE workflow_checkpoints ADD CONSTRAINT workflow_checkpoint_role_type
  CHECK (required_role_id IS NULL OR checkpoint_type IN ('ENTRY','HUMAN','PASSIVE_DELIVERY'));
