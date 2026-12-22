CREATE TABLE profile_field_definitions (
  id uuid PRIMARY KEY,
  field_key text NOT NULL UNIQUE CHECK (field_key ~ '^[a-z][a-z0-9_]{0,63}$'),
  label text NOT NULL CHECK (length(trim(label)) BETWEEN 1 AND 250),
  help_text text NOT NULL DEFAULT '' CHECK (length(help_text)<=1000),
  value_type text NOT NULL CHECK (value_type IN
    ('SHORT_TEXT','LONG_TEXT','NUMBER','DATE','EMAIL','PHONE','BOOLEAN','SINGLE_SELECT')),
  required boolean NOT NULL DEFAULT false,
  all_roles boolean NOT NULL DEFAULT true,
  employee_visible boolean NOT NULL DEFAULT true,
  employee_editable boolean NOT NULL DEFAULT false,
  display_order integer NOT NULL DEFAULT 0 CHECK(display_order BETWEEN 0 AND 10000),
  min_value numeric,
  max_value numeric,
  options jsonb NOT NULL DEFAULT '[]'::jsonb CHECK(jsonb_typeof(options)='array'),
  lifecycle text NOT NULL DEFAULT 'DRAFT' CHECK(lifecycle IN ('DRAFT','ACTIVE','RETIRED')),
  published_at timestamptz,
  version bigint NOT NULL DEFAULT 0 CHECK(version>=0),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CHECK(NOT employee_editable OR employee_visible),
  CHECK(min_value IS NULL OR max_value IS NULL OR min_value<=max_value),
  CHECK(value_type='NUMBER' OR (min_value IS NULL AND max_value IS NULL)),
  CHECK(lifecycle<>'ACTIVE' OR published_at IS NOT NULL)
);
CREATE TABLE profile_field_roles (
  field_id uuid NOT NULL REFERENCES profile_field_definitions,
  role_id uuid NOT NULL REFERENCES roles,
  PRIMARY KEY(field_id,role_id)
);
CREATE TABLE user_profile_values (
  user_id uuid NOT NULL REFERENCES users,
  field_id uuid NOT NULL REFERENCES profile_field_definitions,
  value jsonb NOT NULL CHECK(jsonb_typeof(value) IN ('string','number','boolean')),
  updated_by uuid NOT NULL REFERENCES users,
  version bigint NOT NULL DEFAULT 0 CHECK(version>=0),
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY(user_id,field_id)
);
CREATE INDEX profile_values_fields ON user_profile_values(field_id,user_id);
ALTER TABLE media_files ADD COLUMN upload_profile_user_id uuid REFERENCES users;
ALTER TABLE media_files ADD CONSTRAINT media_single_owner_context
  CHECK(upload_letter_id IS NULL OR upload_profile_user_id IS NULL);
ALTER TABLE media_files ADD CONSTRAINT media_profile_image_type
  CHECK(upload_profile_user_id IS NULL OR media_type IN ('image/jpeg','image/png'));
ALTER TABLE media_files ADD CONSTRAINT media_profile_owner UNIQUE(id,upload_profile_user_id);
CREATE TABLE user_profile_photos (
  user_id uuid PRIMARY KEY REFERENCES users,
  file_id uuid NOT NULL UNIQUE,
  updated_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY(file_id,user_id) REFERENCES media_files(id,upload_profile_user_id)
);
