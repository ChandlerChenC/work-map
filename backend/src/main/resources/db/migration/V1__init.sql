-- ============================================================
-- WorkMap V1: 初始化全部 12 张核心业务表与索引
-- ============================================================

-- ---------- A. 账号、安全与运维域 ----------

CREATE TABLE users (
    id                   TEXT PRIMARY KEY,
    username             TEXT NOT NULL UNIQUE COLLATE NOCASE,
    display_name         TEXT NOT NULL,
    avatar               TEXT,
    password_hash        TEXT NOT NULL,
    account_type         TEXT NOT NULL CHECK (account_type IN ('SYSTEM_ADMIN', 'EMPLOYEE')),
    status               TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    must_change_password INTEGER NOT NULL DEFAULT 0,
    created_at           TEXT NOT NULL,
    updated_at           TEXT NOT NULL
);

CREATE TABLE sessions (
    token_hash  TEXT PRIMARY KEY,
    user_id     TEXT NOT NULL REFERENCES users(id),
    user_agent  TEXT,
    expires_at  TEXT NOT NULL,
    created_at  TEXT NOT NULL
);
CREATE INDEX idx_sessions_user ON sessions(user_id);
CREATE INDEX idx_sessions_expires ON sessions(expires_at);

CREATE TABLE action_tokens (
    token_hash      TEXT PRIMARY KEY,
    type            TEXT NOT NULL CHECK (type IN ('INVITE', 'RESET_PWD')),
    target_user_id  TEXT REFERENCES users(id),
    bind_team_id    TEXT REFERENCES teams(id),
    bind_role       TEXT CHECK (bind_role IN ('MANAGER', 'DEVELOPER')),
    max_uses        INTEGER NOT NULL DEFAULT 1,
    used_count      INTEGER NOT NULL DEFAULT 0,
    expires_at      TEXT NOT NULL,
    created_by      TEXT NOT NULL REFERENCES users(id),
    created_at      TEXT NOT NULL
);
CREATE INDEX idx_action_tokens_target ON action_tokens(target_user_id);

CREATE TABLE audit_logs (
    id            TEXT PRIMARY KEY,
    actor_id      TEXT REFERENCES users(id),
    actor_name    TEXT,
    action        TEXT NOT NULL,
    target_type   TEXT,
    target_id     TEXT,
    target_label  TEXT,
    detail_json   TEXT,
    ip_address    TEXT,
    created_at    TEXT NOT NULL
);
CREATE INDEX idx_audit_created ON audit_logs(created_at DESC);
CREATE INDEX idx_audit_actor ON audit_logs(actor_id);

CREATE TABLE system_settings (
    setting_key   TEXT PRIMARY KEY,
    setting_value TEXT,
    updated_at    TEXT NOT NULL
);

-- ---------- B. 团队、自定义状态、版本与任务域 ----------

CREATE TABLE teams (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL,
    description TEXT,
    status      TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_by  TEXT NOT NULL REFERENCES users(id),
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

CREATE TABLE team_members (
    id        TEXT PRIMARY KEY,
    team_id   TEXT NOT NULL REFERENCES teams(id),
    user_id   TEXT NOT NULL REFERENCES users(id),
    role      TEXT NOT NULL CHECK (role IN ('MANAGER', 'DEVELOPER')),
    joined_at TEXT NOT NULL,
    left_at   TEXT
);
CREATE UNIQUE INDEX uq_team_members_active ON team_members(team_id, user_id) WHERE left_at IS NULL;
CREATE INDEX idx_team_members_user ON team_members(user_id);
CREATE INDEX idx_team_members_team ON team_members(team_id);

CREATE TABLE team_task_statuses (
    id                 TEXT PRIMARY KEY,
    team_id            TEXT NOT NULL REFERENCES teams(id),
    name               TEXT NOT NULL,
    color_hex          TEXT NOT NULL,
    category           TEXT NOT NULL CHECK (category IN ('TODO', 'IN_PROGRESS', 'ON_HOLD', 'BLOCKED', 'DONE', 'CANCELLED')),
    sort_order         INTEGER NOT NULL DEFAULT 0,
    is_default_initial INTEGER NOT NULL DEFAULT 0,
    is_deleted         INTEGER NOT NULL DEFAULT 0,
    lock_version       INTEGER NOT NULL DEFAULT 0,
    created_at         TEXT NOT NULL
);
CREATE UNIQUE INDEX uq_status_name_active ON team_task_statuses(team_id, name) WHERE is_deleted = 0;
CREATE INDEX idx_status_team ON team_task_statuses(team_id);

CREATE TABLE versions (
    id           TEXT PRIMARY KEY,
    team_id      TEXT NOT NULL REFERENCES teams(id),
    name         TEXT NOT NULL,
    is_default   INTEGER NOT NULL DEFAULT 0,
    status       TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    lock_version INTEGER NOT NULL DEFAULT 0,
    created_by   TEXT NOT NULL REFERENCES users(id),
    created_at   TEXT NOT NULL
);
CREATE UNIQUE INDEX uq_versions_default ON versions(team_id) WHERE is_default = 1;
CREATE INDEX idx_versions_team ON versions(team_id);

CREATE TABLE tasks (
    id                TEXT PRIMARY KEY,
    version_id        TEXT NOT NULL REFERENCES versions(id),
    assignee_id       TEXT NOT NULL REFERENCES users(id),
    title             TEXT NOT NULL,
    description       TEXT,
    progress          INTEGER NOT NULL DEFAULT 0 CHECK (progress BETWEEN 0 AND 100),
    initial_progress  INTEGER NOT NULL DEFAULT 0 CHECK (initial_progress BETWEEN 0 AND 100),
    status_id         TEXT NOT NULL REFERENCES team_task_statuses(id),
    root_task_id      TEXT,
    prev_task_id      TEXT REFERENCES tasks(id),
    carryover_count   INTEGER NOT NULL DEFAULT 0,
    carryover_status  TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (carryover_status IN ('ACTIVE', 'DONE', 'CARRIED_OVER')),
    lock_version      INTEGER NOT NULL DEFAULT 0,
    assigned_at       TEXT NOT NULL,
    created_by        TEXT NOT NULL REFERENCES users(id),
    created_at        TEXT NOT NULL,
    updated_at        TEXT NOT NULL
);
CREATE INDEX idx_tasks_version ON tasks(version_id);
CREATE INDEX idx_tasks_assignee ON tasks(assignee_id, carryover_status);
CREATE INDEX idx_tasks_root ON tasks(root_task_id);
CREATE INDEX idx_tasks_prev ON tasks(prev_task_id);

CREATE TABLE task_notes (
    id                   TEXT PRIMARY KEY,
    task_id              TEXT NOT NULL REFERENCES tasks(id),
    author_id            TEXT NOT NULL REFERENCES users(id),
    content              TEXT NOT NULL,
    progress_snapshot    INTEGER,
    status_name_snapshot TEXT,
    note_type            TEXT NOT NULL DEFAULT 'USER' CHECK (note_type IN ('USER', 'SYSTEM')),
    created_at           TEXT NOT NULL
);
CREATE INDEX idx_notes_task ON task_notes(task_id);
CREATE INDEX idx_notes_created ON task_notes(created_at);

-- ---------- C. 站内协同通知域 ----------

CREATE TABLE notifications (
    id           TEXT PRIMARY KEY,
    recipient_id TEXT NOT NULL REFERENCES users(id),
    team_id      TEXT REFERENCES teams(id),
    version_id   TEXT REFERENCES versions(id),
    task_id      TEXT REFERENCES tasks(id),
    event_type   TEXT NOT NULL CHECK (event_type IN (
        'TASK_ASSIGNED', 'TASK_REASSIGNED_IN', 'TASK_REASSIGNED_OUT',
        'TASK_NOTE_ADDED', 'VERSION_CARRIED_OVER')),
    title        TEXT NOT NULL,
    payload_json TEXT,
    is_read      INTEGER NOT NULL DEFAULT 0,
    created_at   TEXT NOT NULL
);
CREATE INDEX idx_notifications_recipient ON notifications(recipient_id, is_read, created_at DESC);
CREATE INDEX idx_notifications_task ON notifications(task_id);

-- ---------- 默认系统配置 ----------

INSERT INTO system_settings(setting_key, setting_value, updated_at) VALUES
    ('allow_create_team_by_employee', 'true',  strftime('%Y-%m-%dT%H:%M:%SZ','now')),
    ('session_ttl_hours',             '168',   strftime('%Y-%m-%dT%H:%M:%SZ','now')),
    ('backup_enabled',                'true',  strftime('%Y-%m-%dT%H:%M:%SZ','now')),
    ('backup_cron',                   '0 0 3 * * *', strftime('%Y-%m-%dT%H:%M:%SZ','now')),
    ('auto_backup_retain',            '14',    strftime('%Y-%m-%dT%H:%M:%SZ','now')),
    ('manual_backup_retain',          '5',     strftime('%Y-%m-%dT%H:%M:%SZ','now'));