CREATE TABLE IF NOT EXISTS download_counts (
  id TEXT PRIMARY KEY,
  clicks INTEGER NOT NULL DEFAULT 0,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT OR IGNORE INTO download_counts (id, clicks) VALUES ('macos', 0);
