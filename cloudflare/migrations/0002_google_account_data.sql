-- Additive Google-account-scoped sync. Legacy sync_data remains untouched.
CREATE TABLE IF NOT EXISTS google_account_data (
  google_sub_hash TEXT PRIMARY KEY,
  data_ciphertext TEXT NOT NULL,
  data_iv TEXT NOT NULL,
  schema_version INTEGER NOT NULL DEFAULT 1,
  updated_at INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_google_account_data_updated_at
  ON google_account_data(updated_at);

CREATE TABLE IF NOT EXISTS google_sessions (
  token_hash TEXT PRIMARY KEY,
  google_sub_hash TEXT NOT NULL,
  expires_at INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_google_sessions_expiry
  ON google_sessions(expires_at);
