-- ============================================================
-- WorkMap V2: 优化方案 V1
-- 1) 账号等级：主管 / 普通员工
-- 2) 多负责人任务明细 task_assignees
-- 3) 系统标题、主管自主建队策略
-- 注意：不要修改 V1，迁移器会校验已应用脚本 checksum。
-- ============================================================

-- ---------- 1. 账号等级 ----------
-- SYSTEM_ADMIN/EMPLOYEE 仍是“管理员/员工”域；account_level 仅区分员工中的主管与普通员工。
ALTER TABLE users ADD COLUMN account_level TEXT NOT NULL DEFAULT 'EMPLOYEE';

-- 存量活跃团队管理者自动提升为主管，保持原有建队体验；管理员可在后台再调整。
UPDATE users
SET account_level = 'SUPERVISOR'
WHERE account_type = 'EMPLOYEE'
  AND EXISTS (
      SELECT 1 FROM team_members m
      WHERE m.user_id = users.id AND m.role = 'MANAGER' AND m.left_at IS NULL
  );

CREATE INDEX idx_users_account_level ON users(account_level);

-- ---------- 2. 多负责人任务明细 ----------
CREATE TABLE task_assignees (
    id               TEXT PRIMARY KEY,
    task_id          TEXT NOT NULL REFERENCES tasks(id),
    user_id          TEXT NOT NULL REFERENCES users(id),
    progress         INTEGER NOT NULL DEFAULT 0 CHECK (progress BETWEEN 0 AND 100),
    initial_progress INTEGER NOT NULL DEFAULT 0 CHECK (initial_progress BETWEEN 0 AND 100),
    status_id        TEXT NOT NULL REFERENCES team_task_statuses(id),
    lock_version     INTEGER NOT NULL DEFAULT 0,
    assigned_at      TEXT NOT NULL,
    left_at          TEXT,
    created_at       TEXT NOT NULL,
    updated_at       TEXT NOT NULL
);
CREATE UNIQUE INDEX uq_task_assignees_active
    ON task_assignees(task_id, user_id) WHERE left_at IS NULL;
CREATE INDEX idx_task_assignees_user ON task_assignees(user_id);
CREATE INDEX idx_task_assignees_task ON task_assignees(task_id);
CREATE INDEX idx_task_assignees_status ON task_assignees(status_id);

-- 回填现有单负责人任务：每个任务生成一条成员明细。
INSERT INTO task_assignees(id, task_id, user_id, progress, initial_progress, status_id,
                           lock_version, assigned_at, left_at, created_at, updated_at)
SELECT 'ta_' || lower(hex(randomblob(8))), id, assignee_id, progress, initial_progress, status_id,
       0, assigned_at, NULL, created_at, updated_at
FROM tasks;

-- ---------- 3. 系统标题与建队策略 ----------
INSERT INTO system_settings(setting_key, setting_value, updated_at)
SELECT 'system_title', 'WorkMap', strftime('%Y-%m-%dT%H:%M:%SZ','now')
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'system_title');

INSERT INTO system_settings(setting_key, setting_value, updated_at)
SELECT 'allow_create_team_by_manager',
       COALESCE((SELECT setting_value FROM system_settings WHERE setting_key = 'allow_create_team_by_employee'), 'true'),
       strftime('%Y-%m-%dT%H:%M:%SZ','now');

DELETE FROM system_settings WHERE setting_key = 'allow_create_team_by_employee';
