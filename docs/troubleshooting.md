# 故障排查

## 启动失败

- 先查看 `data/logs/workmap-error.log` 与 `data/logs/workmap-app.log`；
- 确认使用 JDK 21+ 启动：`java -version`；
- 若端口被占用，修改 `server.port` 或设置 `WORKMAP_PORT`；
- 若迁移失败，检查 `data/workmap.db` 是否可写、磁盘空间是否充足，以及是否修改过已应用的迁移脚本。

## 无法登录 / 忘记管理员密码

- 确认账号未被禁用、会话未过期；
- 管理员密码遗忘时停止或保留服务运行，直接执行：

```bash
java -jar workmap.jar --reset-admin
```

该 CLI 不绑定 HTTP 端口，不会与运行中的实例冲突；重置后所有管理员会话失效。

## 数据目录与备份

- 默认数据在运行目录的 `./data/`；若从其他目录启动 JAR，数据目录也会随之变化，建议显式设置 `WORKMAP_DATA_DIR`；
- 备份位于 `data/backups/`，恢复前管理后台会执行 `integrity_check`、schema 版本与计数校验；
- 旧版本备份会自动补执行缺失迁移；若提示校验失败，先确认上传的是未损坏的 SQLite 文件，并保留恢复前自动生成兜底快照；
- 热恢复会使全部会话失效并断开 SSE，建议在维护窗口执行。

## 反向代理后 IP 为 127.0.0.1

开启 `workmap.trust-forwarded-headers: true`（或 `WORKMAP_TRUST_PROXY=true`），并确保反向代理正确传递 `X-Forwarded-For`。仅在内网受信任代理后开启。

## HTTPS 下无法保持登录

- 将 `workmap.cookie-secure` 设为 `true`；
- 确认浏览器访问的是 HTTPS，且证书有效；
- 确认反向代理未错误改写 Cookie 的 `Secure` / `SameSite` 属性。

## 实时通知不更新

- 检查浏览器 / 反向代理是否缓冲了 `/api/events` 的 SSE 响应；
- 确认代理的超时时间足够长，未主动断开长连接；
- 刷新页面后前端会自动重建 SSE 连接。

## 验收时间或延期按钮不可用

- 首次验收时间必须晚于当前时间；
- 验收时间设置后，普通开发不能直接修改，只有团队主管可修改；
- 延期必须填写原因，且新验收时间必须晚于当前验收时间和当前时间；
- 结转任务为只读，不能修改验收时间或申请延期；
- 若提示 `409 CONCURRENT_MODIFICATION`，请刷新任务后重试。

## Maven 下载缓慢

- 使用项目自带的直连 Maven Central 配置：

```bash
mvn -s maven-settings.xml clean package -DskipTests
```

- 或删除 `-s maven-settings.xml`，使用本机 `~/.m2/settings.xml` 中的仓库镜像；
- 国内网络可配置可用的 Maven 镜像。

## 前端构建失败

- 确认 Node.js 20+ 与 npm 版本；
- 删除 `frontend/node_modules` 后重新执行 `npm install`（或 CI 使用 `npm ci`）；
- 先单独运行 `npm run typecheck` 定位 TypeScript 错误。

## 数据量与性能

- SQLite 单写连接适合约 50 人级团队；
- 避免在单个团队中堆积过多已归档版本和超长历史；可通过管理后台备份后清理旧快照；
- 更大规模部署建议迁移到 PostgreSQL（DAO 使用命名参数 SQL，迁移成本相对可控）。

## 日志与脱敏

- 应用日志不记录明文密码、原始会话串与一次性令牌；
- 提交 Issue 前请移除日志与截图中的 Cookie、账号、任务内容等敏感信息。
