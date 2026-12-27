# 部署与运维

## 运行环境

- JDK 21（仅运行需要，无需安装 Node.js / Maven / Docker）
- 单个可执行 JAR：`backend/target/workmap.jar`
- 默认数据目录为运行目录下的 `./data/`

## 配置

外置 `application.yml` 与 JAR 同目录即可覆盖默认值；也可使用环境变量。完整示例见 [`deploy/application.yml`](../deploy/application.yml)。

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `server.port` | `WORKMAP_PORT` | `8080` | HTTP 端口 |
| `workmap.data-dir` | `WORKMAP_DATA_DIR` | `./data` | 主库、备份、日志根目录 |
| `workmap.log-dir` | `WORKMAP_LOG_DIR` | `<data-dir>/logs` | Log4j2 日志目录 |
| `workmap.cookie-secure` | `WORKMAP_COOKIE_SECURE` | `false` | HTTPS 反代下设为 `true` |
| `workmap.trust-forwarded-headers` | `WORKMAP_TRUST_PROXY` | `false` | 仅受信任内网反代后开启 |
| `workmap.db-pool-size` | — | `1` | SQLite 写池上限，默认 1 消除写锁竞争 |
| `workmap.backup.cron` | — | `0 0 3 * * *` | Spring 6 段 Cron，后台可动态修改 |

运行期可在线修改（`/admin/system`）：员工自主建队开关、会话有效期、自动备份开关、Cron、自动/人工快照保留份数。

### 数据目录

```text
data/
├── workmap.db            # SQLite 主库（同级 -wal / -shm）
├── backups/
│   ├── auto-daily-YYYYMMDD.db
│   ├── manual-*.db
│   ├── auto-pre-restore-*.db
│   └── upload-*.db
└── logs/
    ├── workmap-app.log
    ├── workmap-error.log
    └── archive/*.log.gz
```

## 直接运行

```bash
mkdir -p /opt/workmap && cd /opt/workmap
cp /path/to/workmap.jar .
cp /path/to/deploy/application.yml .    # 可选，按需修改
java -Xms64m -Xmx256m -jar workmap.jar
```

Windows 可直接双击 `scripts/start.cmd`，或按后台服务方式部署。

- 首次启动后访问 `http://<服务器>:8080/`，会自动进入 `/setup` 创建唯一的系统管理员；提交后初始化入口永久锁定。
- 管理员登录后进入 `/admin`，员工登录后进入思维导图工作台。
- 健康检查：`GET /api/health`。

## 反向代理与 HTTPS

- 置于 Nginx / Caddy 等反向代理后，建议：
  - 设置 `workmap.cookie-secure: true`（或 `WORKMAP_COOKIE_SECURE=true`）；
  - 设置 `workmap.trust-forwarded-headers: true`（或 `WORKMAP_TRUST_PROXY=true`），并确保代理正确传递 `X-Forwarded-For`；
  - 将 HTTP 请求重定向至 HTTPS；
  - 适当放宽反向代理超时时间，避免阻塞 SSE（`/api/events`）与备份上传（最大 512MB）。

> 仅在受信任的内网反向代理之后开启 `trust-forwarded-headers`，否则客户端可伪造来源 IP。

## systemd（Linux）

```bash
sudo useradd -r -s /bin/false workmap
sudo mkdir -p /opt/workmap && sudo chown -R workmap:workmap /opt/workmap
sudo cp workmap.jar application.yml /opt/workmap/
sudo cp deploy/workmap.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now workmap
sudo journalctl -u workmap -f
```

`deploy/workmap.service` 已配置 `-Xms64m -Xmx256m`、失败自动重启、`TimeoutStopSec=20`（保证优雅停机与 WAL checkpoint）。

## WinSW（Windows）

1. 下载 WinSW-x64，重命名为 `workmap-service.exe`；
2. 与 `workmap.jar`、`application.yml`、重命名后的 `workmap-service.xml` 同目录；
3. 管理员执行 `workmap-service.exe install && workmap-service.exe start`。

## 升级

1. 停止服务；
2. 在 `/admin/system` 手动备份，或确认自动备份已完成；
3. 替换 `workmap.jar`（数据与配置在 JAR 外，不受影响）；
4. 启动服务，迁移器会自动应用新增 `V*__*.sql`。

数据库结构升级按 `V1 → V2 → V3` 自动执行；旧版本备份恢复时会自动补执行缺失迁移。升级跨度较大时，建议先在测试环境用生产数据副本验证。

## 备份与恢复

- 自动备份：默认每日 `03:00` 执行 `VACUUM INTO`，按保留策略滚动清理；
- 人工备份：管理后台 `/admin/system` 可创建手动快照、下载或上传备份文件；
- 恢复：预览校验（文件头、`integrity_check`、计数、schema 版本）→ 生成恢复前兜底快照 → 热替换数据库 → 清除全部会话并断开 SSE；
- 恢复会短暂阻塞新请求并使所有用户重新登录，建议在维护窗口执行。

## 忘记管理员密码（本地救场）

```bash
java -jar workmap.jar --reset-admin
```

- **不绑定 HTTP 端口**，不会与正在运行的服务冲突；
- 直连主库重置唯一管理员密码、重新启用账号并清空其全部会话；
- 新密码仅在终端明文打印一次，随后进程立即退出。

## 常用 API 分组

| 分组 | 路径前缀 |
|---|---|
| 认证与邀请 | `/api/auth/**` |
| 导图与待办 | `/api/mindmap/**`、`/api/todos/**` |
| 通知与 SSE | `/api/notifications/**`、`/api/events` |
| 团队/成员/状态 | `/api/teams/**`、`/api/employees/selectable` |
| 版本/任务/复盘 | `/api/versions/**`、`/api/tasks/**` |
| 独立后台 | `/api/admin/**`（仅 `SYSTEM_ADMIN`） |
| 健康探活 | `/api/health`（公开） |

详见 [api.md](api.md)。

## 故障排查

见 [troubleshooting.md](troubleshooting.md)。
