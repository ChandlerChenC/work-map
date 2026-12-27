-- ============================================================
-- WorkMap V3: 任务验收时间、延期与验收历史
-- 不改 V1/V2，迁移器会校验已应用脚本 checksum。
-- ============================================================

ALTER TABLE tasks ADD COLUMN acceptance_at TEXT;
ALTER TABLE tasks ADD COLUMN original_acceptance_at TEXT;
ALTER TABLE tasks ADD COLUMN acceptance_set_by TEXT REFERENCES users(id);
ALTER TABLE tasks ADD COLUMN acceptance_set_at TEXT;
ALTER TABLE tasks ADD COLUMN extension_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE tasks ADD COLUMN ever_extended INTEGER NOT NULL DEFAULT 0;
ALTER TABLE tasks ADD COLUMN last_extension_at TEXT;

CREATE INDEX idx_tasks_acceptance ON tasks(acceptance_at);

CREATE TABLE task_deadline_history (
    id                 TEXT PRIMARY KEY,
    task_id            TEXT NOT NULL REFERENCES tasks(id),
    event_type         TEXT NOT NULL CHECK (event_type IN ('INITIAL_SET', 'MANAGER_CHANGE', 'EXTENDED')),
    old_acceptance_at  TEXT,
    new_acceptance_at  TEXT NOT NULL,
    operator_id        TEXT NOT NULL REFERENCES users(id),
    reason             TEXT,
    extension_no       INTEGER,
    created_at         TEXT NOT NULL
);
CREATE INDEX idx_task_deadline_history_task ON task_deadline_history(task_id, created_at);
