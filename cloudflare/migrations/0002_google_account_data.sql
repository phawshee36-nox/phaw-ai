-- Phaw AI Google-account scoped cloud data (additive; preserves legacy sync_data).
-- Apply only after backing up the existing D1 database.
CREATE TABLE IF NOT EXISTS google_account_data (
  google_sub_hash TEXT PRIMARY KEY,
  data_json TEXT NOT NULL,
  schema_version INTEGER NOT NULL DEFAULT 1,
  updated_at INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_google_account_data_updated_at
  ON google_account_data(updated_at);
