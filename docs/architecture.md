# 架构设计

## 技术栈

| 层级 | 选型 |
|---|---|
| 后端 | Java 21、Spring Boot 3.4、Spring MVC、`JdbcClient`、Log4j2 |
| 数据库 | SQLite（WAL、单写连接、HikariCP） |
| 前端 | React 19、TypeScript、Vite 6、`@xyflow/react` |
| 构建 | Maven、npm；前端产物内嵌到单个可执行 JAR |
| 部署 | 单 JAR，零外部数据库、零中间件、免 Docker |

## 工程结构

```text
WorkMap/
├── .github/                    # CI、Dependabot、Issue / PR 模板
├── backend/                    # Spring Boot 3.4 / Java 21
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/workmap/
│       │   │   ├── common/     # 统一错误体、校验、ID、哈希
│       │   │   ├── config/     # 数据源热切换、迁移器、拦截器注册、SPA 回退
│       │   │   ├── controller/ # 业务 API 与 /api/admin/** 独立接口域
│       │   │   ├── dto/        # 请求体
│       │   │   ├── mapper/     # JdbcClient DAO
│       │   │   ├── model/      # 领域记录与视图
│       │   │   ├── security/   # 会话拦截、双轨隔离、CSRF、限流、Cookie
│       │   │   └── service/    # 认证、导图投影、状态引擎、结转、通知/SSE、复盘、备份、后台治理
│       │   └── resources/
│       │       ├── application.yml
│       │       ├── log4j2-spring.xml
│       │       ├── db/migration/   # V1 / V2 / V3 迁移脚本
│       │       └── static/         # 前端构建产物（构建时生成，不入库）
│       └── test/
├── frontend/                   # React 19 + TypeScript + Vite + @xyflow/react
│   └── src/
│       ├── api/ auth/ hooks/ utils/
│       ├── brand/ components/
│       ├── features/mindmap/   # 画布、节点、任务抽屉、设置、版本、复盘、待办、通知
│       ├── pages/              # 登录 / 初始化 / 邀请 / 改密 / 工作台
│       ├── pages/admin/        # 后台五大模块
│       └── styles.css
├── deploy/                     # 外置配置示例、systemd、WinSW
├── docs/                       # 项目文档与截图
├── scripts/                    # 构建与启动脚本
├── maven-settings.xml          # 可选：直连 Maven Central
├── LICENSE
└── README.md
```

## 数据模型

核心业务表共 14 张，随 `V1` / `V2` / `V3` 迁移逐步建立：

| 分类 | 数据表 |
|---|---|
| 账号与安全 | `users`、`sessions`、`action_tokens`、`audit_logs`、`system_settings` |
| 组织 | `teams`、`team_members`、`team_task_statuses` |
| 版本与任务 | `versions`、`tasks`、`task_assignees`、`task_notes` |
| 协作 | `notifications` |
| 验收与延期 | `task_deadline_history` |

关键字段：

- `tasks` 保存任务汇总信息、`lock_version`、`root_task_id` 血缘、结转信息，以及 V3 新增的 `acceptance_at`、`original_acceptance_at`、`acceptance_set_by`、`extension_count`、`ever_extended` 等验收字段；
- `task_assignees` 保存各成员独立的 `progress / initial_progress / status / 备注`，任务汇总由 `TaskAggregationService` 按未取消成员重新计算；
- `task_deadline_history` 记录 `INITIAL_SET`、`MANAGER_CHANGE`、`EXTENDED` 三类事件及旧值、新值、操作人、原因、延期序号。

## 关键实现说明

### 1. 为什么没用 Flyway

Flyway 社区版不支持 SQLite（无 `flyway-database-sqlite` 模块）。本项目实现了**等价的轻量版本化迁移器**（`MigrationRunner`）：

- 启动时扫描 `classpath:db/migration/V{version}__{desc}.sql`；
- 校验 SHA-256，禁止篡改已应用脚本；
- 在单事务中执行并在 `schema_history` 中登记版本；
- 行为与 Flyway 的“启动自动建表/升级”一致，且不增加外部依赖。

### 2. SQLite 可靠性

- 每个连接：`WAL`、`synchronous=NORMAL`、`foreign_keys=ON`、`busy_timeout=5000`；
- 写连接池上限默认 1，配合 WAL 保证读不阻塞写、写不触发 `SQLITE_BUSY`；
- 优雅停机会执行 `PRAGMA wal_checkpoint(TRUNCATE)` 将 WAL 合并落盘；
- 备份通过 `VACUUM INTO` 生成一致性单文件快照。

### 3. 无重启热恢复

`ReloadableDataSource` 以读写锁包装 Hikari 连接池：

1. 预览备份：文件头、`PRAGMA integrity_check`、员工/团队/管理员计数、`schema_history` 版本比对；
2. 生成恢复前兜底快照；
3. 关闭旧连接池 → 原子替换 `.db` → 清理旧 `-wal/-shm` → 重建连接池；
4. 清除恢复后库中的全部 `sessions` 并断开 SSE，强制重新登录；
5. 前端跳转登录页。

对旧版本备份，恢复后会自动补执行缺失迁移；迁移失败时保留兜底快照。

### 4. SSE 与通知

- `/api/events` 为内存连接池（每用户最多 3 条、30 分钟超时、20 秒心跳）；
- 任务分配/改派/备注/结转/验收变更写入 `notifications` 并即时推送；
- 任务改派转出额外推送 `task_reassigned_out`，前端顶部常驻 Banner，避免原负责人继续无效工作；
- 所有数据变更同时广播 `workspace_changed`，前端去抖后拉取最新导图。

### 5. 并发控制

`tasks`、`versions`、`team_task_statuses` 均含 `lock_version`。写操作以 `WHERE id=? AND lock_version=?` 条件更新；影响行数为 0 时返回 `409 CONCURRENT_MODIFICATION`，前端保留草稿并提供“拉取最新数据”。

验收时间更新同样使用乐观锁，并禁止修改 `CARRIED_OVER` 只读结转任务。

### 6. 安全设计

- 统一登录入口，管理员与员工登录后自动进入对应工作区；
- 会话 Cookie 默认 `HttpOnly`、`SameSite=Lax`，HTTPS 下可开启 `Secure`；
- 除公开认证端点和健康检查外，写请求必须携带 `X-Requested-With: WorkMap`；
- `AuthInterceptor` 负责会话与作用域鉴权，`SYSTEM_ADMIN` 与 `EMPLOYEE` 物理隔离，跨团队 ID 探测统一返回 `403 ACCESS_DENIED`；
- 登录失败限流、一次性临时密码、15 分钟单次重置链接、首次登录强制改密；
- 冷启动 `/setup` 初始化完成后永久锁定；`--reset-admin` 仅作为本地救场 CLI，不绑定 HTTP 端口。

### 7. 前端架构

- React 19 + TypeScript strict 模式，Vite 负责构建并输出到 `backend/src/main/resources/static`；
- `@xyflow/react` 渲染思维导图；桌面端按“版本 → 成员 → 任务”布局，移动端切换为 `MobileMindMapList` 纵向列表；
- `BrandProvider` 提供可配置的系统标题；`useIsMobile` / CSS 断点共同驱动响应式布局；
- `TaskDrawer` 集中承载多负责人进度、备注、验收时间设定、延期申请与历史查看。

### 8. 日志

`log4j2-spring.xml`：

- 全量 `workmap-app.log`（INFO）与 `workmap-error.log`（WARN/ERROR）；
- 按天 + 单文件 50MB 双维度切割，历史 `.log.gz` 压缩；
- 自动删除 30 天前归档；归档总量超过 1GB 时优先淘汰最旧文件；
- 日志不打印明文密码、原始会话串与一次性令牌。

> CLI `--reset-admin` 为设计要求的本地救场例外：新密码仅在终端展示一次。

## 扩展指南

- **新增数据库字段或表**：在 `backend/src/main/resources/db/migration/` 新增 `V{n}__{desc}.sql`，并在 `ApplicationSmokeTest` 中同步表清单；
- **新增后端接口**：沿用 `Controller → Service → Mapper` 分层，写操作补齐鉴权、审计与 SSE 广播；
- **新增前端页面/组件**：复用现有样式变量与响应式断点，注意桌面端与移动端两套展示路径；
- 详细开发流程见 [development.md](development.md)，部署与运维见 [deployment.md](deployment.md)。
