-- Persistent Cloud Check-in photos per visited temple (backend-only service_role access; RLS enabled with zero client grants).

CREATE TABLE checkins (
  user_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  temple_id TEXT NOT NULL,
  image_b64 TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  PRIMARY KEY (user_id, temple_id)
);

CREATE INDEX checkins_user_updated_idx ON checkins (user_id, updated_at DESC);

ALTER TABLE checkins ENABLE ROW LEVEL SECURITY;
