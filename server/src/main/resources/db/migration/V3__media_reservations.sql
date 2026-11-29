-- Reserve file identity before touching the filesystem. Only READY rows require validated metadata.
ALTER TABLE media_files
  ALTER COLUMN size_bytes DROP NOT NULL,
  ALTER COLUMN sha256 DROP NOT NULL,
  ADD COLUMN cleanup_after timestamptz,
  ADD CONSTRAINT media_ready_metadata CHECK (
    state <> 'READY' OR (
      size_bytes IS NOT NULL AND sha256 IS NOT NULL AND ready_at IS NOT NULL
    )
  );

CREATE INDEX media_reconcile ON media_files ((COALESCE(cleanup_after, expires_at)), id);
