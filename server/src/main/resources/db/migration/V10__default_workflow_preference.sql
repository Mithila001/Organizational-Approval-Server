-- Personal convenience only: never grants workflow access.
ALTER TABLE users ADD COLUMN default_workflow_id uuid REFERENCES workflows(id) ON DELETE SET NULL;
