-- Support the shared Letter grant projection and stable, workflow-scoped queue pages.
-- Existing recipient/staffing/participation indexes in V5 cover the actor side of these joins.
CREATE INDEX letters_workflow_identity ON letters (workflow_id, id) WHERE workflow_id IS NOT NULL;
CREATE INDEX workflow_tasks_pending_letter ON workflow_tasks (letter_id, id) WHERE state = 'PENDING';
CREATE INDEX workflow_dispatches_completed_letter ON workflow_dispatches (letter_id, id)
  WHERE state = 'COMPLETED';
