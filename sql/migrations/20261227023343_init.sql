-- Initial schema for temple-walk persistent storage (backend-only service_role access; RLS enabled with zero client grants).

CREATE TABLE accounts (
  id TEXT PRIMARY KEY,
  username TEXT NOT NULL,
  username_key TEXT NOT NULL UNIQUE,
  salt_b64 TEXT NOT NULL,
  hash_b64 TEXT NOT NULL,
  iterations INTEGER NOT NULL CHECK (iterations >= 600000),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE sessions (
  token_hash_b64 TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  created_at BIGINT NOT NULL,
  expires_at BIGINT NOT NULL
);

CREATE INDEX sessions_user_created_idx ON sessions (user_id, created_at DESC);
CREATE INDEX sessions_expiry_idx ON sessions (expires_at);

CREATE TABLE visits (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  temple_id TEXT NOT NULL,
  day INTEGER NOT NULL,
  km DOUBLE PRECISION NOT NULL,
  visited_at TEXT NOT NULL,
  UNIQUE (user_id, temple_id)
);

CREATE INDEX visits_user_id_idx ON visits (user_id, id);

CREATE TABLE walk_days (
  user_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  day INTEGER NOT NULL,
  steps INTEGER NOT NULL DEFAULT 0,
  km DOUBLE PRECISION NOT NULL DEFAULT 0,
  PRIMARY KEY (user_id, day)
);

CREATE TABLE user_kv (
  user_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  k TEXT NOT NULL,
  v TEXT NOT NULL,
  PRIMARY KEY (user_id, k)
);

CREATE TABLE user_activity (
  user_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  d TEXT NOT NULL,
  PRIMARY KEY (user_id, d)
);

ALTER TABLE accounts ENABLE ROW LEVEL SECURITY;
ALTER TABLE sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE visits ENABLE ROW LEVEL SECURITY;
ALTER TABLE walk_days ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_kv ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_activity ENABLE ROW LEVEL SECURITY;
