-- Progress markers for explicit, local-only development initialization.
ALTER TABLE development_initializations
  ADD COLUMN fixture_stage integer NOT NULL DEFAULT 0 CHECK (fixture_stage BETWEEN 0 AND 3),
  ADD COLUMN fixture_extended boolean NOT NULL DEFAULT false;
