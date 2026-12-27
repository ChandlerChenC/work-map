# API 说明

## 约定

- 所有接口均为 JSON（导出接口返回文件流）；
- 会话通过 Cookie `WORKMAP_SESSION` 传递：`HttpOnly`、`SameSite=Lax`，HTTPS 下建议启用 `Secure`；
- 除公开认证端点与健康检查外，所有写请求必须携带：

```http
X-Requested-With: WorkMap
```

- 前端开发时通过 Vite 将 `/api` 代理到后端 `http://127.0.0.1:8080`；
- 时间字段为 ISO-8601 字符串（UTC 偏移），前端按本地时区展示。

## 统一错误体

```json
{
  "code": "CONCURRENT_MODIFICATION",
  "message": "任务已被其他成员更新，请刷新后重试",
  "details": null,
  "timestamp": "..."
}
```

常见错误码：

| HTTP | `code` | 说明 |
|---|---|---|
| 400 | `BAD_REQUEST` | 请求参数缺失、格式错误或业务校验失败 |
| 401 | `UNAUTHORIZED` / `SESSION_EXPIRED` | 未登录、会话失效或用户名密码错误 |
| 403 | `CSRF_REQUIRED` | 写请求缺少 `X-Requested-With: WorkMap` |
| 403 | `ACCESS_DENIED` | 无权限或跨团队访问 |
| 403 | `ADMIN_ONLY` / `EMPLOYEE_ONLY` | 管理员与员工接口域隔离 |
| 403 | `PASSWORD_CHANGE_REQUIRED` | 首次登录需先修改密码 |
| 403 | `ACCEPTANCE_LOCKED` | 验收时间已被锁定，仅团队主管可修改 |
| 404 | `NOT_FOUND` | 资源不存在 |
| 405 | `METHOD_NOT_ALLOWED` | 不支持的请求方法 |
| 409 | `CONCURRENT_MODIFICATION` | 乐观锁冲突，需刷新后重试 |
| 409 | `STATUS_IN_USE`、`TOKEN_EXPIRED`、`NO_DEFAULT_VERSION` 等 | 业务状态冲突（状态引用、令牌失效、缺少默认版本等） |
| 429 | `LOGIN_RATE_LIMITED` | 登录尝试过于频繁 |
| 500 | `INTERNAL_ERROR` | 服务端异常 |

## API 分组

| 分组 | 路径前缀 |
|---|---|
| 认证与邀请 | `/api/auth/**` |
| 导图与待办 | `/api/mindmap/**`、`/api/todos/**` |
| 通知与 SSE | `/api/notifications/**`、`/api/events` |
| 团队/成员/状态 | `/api/teams/**`、`/api/employees/selectable` |
| 版本/任务/复盘 | `/api/versions/**`、`/api/tasks/**` |
| 独立后台 | `/api/admin/**`（仅 `SYSTEM_ADMIN`） |
| 健康探活 | `/api/health`（公开） |

## 验收时间与延期接口

### 设置 / 修改验收时间

`PATCH /api/tasks/{taskId}/acceptance`

请求体：

```json
{
  "acceptanceAt": "2026-12-31T10:00:00.000Z",
  "lockVersion": 3
}
```

规则：

- 尚未设置验收时间：任务负责人或团队主管可设置，时间必须晚于当前时间；
- 已设置验收时间：仅团队主管可修改；普通开发调用返回 `403 ACCEPTANCE_LOCKED`；
- 主管修改不计入延期次数；`originalAcceptanceAt` 保持首次设置值不变；
- 已结转任务（`CARRIED_OVER`）只读。

### 申请延期

`POST /api/tasks/{taskId}/extensions`

请求体：

```json
{
  "acceptanceAt": "2027-01-15T10:00:00.000Z",
  "reason": "联调环境延迟，补充回归时间",
  "lockVersion": 4
}
```

规则：

- 任务负责人或团队主管可发起；
- 必须已有验收时间，且 `reason` 必填；
- 新验收时间必须晚于当前验收时间与当前时间；
- 不覆盖首次验收时间；`extensionCount` 递增，`everExtended` 置为 `true`，任务永久标红；
- 延期次数不限，每次延期写入 `task_deadline_history`。

### 查询验收历史

`GET /api/tasks/{taskId}/deadline-history`

返回记录包含：`eventType`（`INITIAL_SET` / `MANAGER_CHANGE` / `EXTENDED`）、旧值、新值、操作人、原因、延期序号与时间。

## 并发控制

任务、版本、团队状态等写操作使用 `lockVersion` 乐观锁。若客户端提交的版本号已过期，接口返回 `409 CONCURRENT_MODIFICATION`，响应不含敏感数据；前端保留用户草稿并提供“拉取最新数据”。

## 实时事件

`GET /api/events` 建立 SSE 连接，推送站内通知与 `workspace_changed` 等工作区变更事件。连接失效后前端自动重连；热恢复数据库时服务端会主动断开所有 SSE 连接。
