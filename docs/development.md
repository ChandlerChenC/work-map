# 本地开发指南

## 环境要求

| 工具 | 版本 |
|---|---|
| JDK | 21+ |
| Maven | 3.9+ |
| Node.js | 20+ |
| npm | 10+ |

## 启动后端

```bash
cd backend
mvn spring-boot:run
```

默认监听 `http://127.0.0.1:8080`，数据写入运行目录下的 `./data/`。

如果所在网络访问 Maven Central 较慢，可删除 `-s` 使用本机 `~/.m2/settings.xml`，或使用项目自带的直连配置：

```bash
mvn -s ../maven-settings.xml spring-boot:run
```

首次启动后访问 `http://127.0.0.1:8080/`，会自动进入 `/setup` 创建唯一的系统管理员。

## 启动前端

```bash
cd frontend
npm install
npm run dev
```

Vite 默认监听 `http://127.0.0.1:5173`，并将 `/api` 代理到 `http://127.0.0.1:8080`。开发时前端独立运行，无需反复打包 JAR。

### 前端脚本

| 命令 | 说明 |
|---|---|
| `npm run dev` | 启动 Vite 开发服务器 |
| `npm run typecheck` | 仅运行 TypeScript 类型检查 |
| `npm run build` | 类型检查并构建到 `backend/src/main/resources/static` |
| `npm run preview` | 预览构建产物 |

## 一体化构建

Linux / macOS：

```bash
./scripts/build.sh
```

Windows：

```bat
scripts\build.cmd
```

等价手动步骤：

```bash
cd frontend
npm install
npm run build

cd ../backend
mvn -s ../maven-settings.xml clean package -DskipTests
# 或使用默认 Maven 配置：mvn clean package -DskipTests
```

产物：`backend/target/workmap.jar`（含内嵌 Tomcat、SQLite 驱动与前端静态资源）。

## 测试

后端冒烟测试会在隔离的临时数据目录中验证 Spring 上下文、SQLite 初始化和迁移器：

```bash
mvn -B -f backend/pom.xml test
```

前端当前以严格的 TypeScript 检查和 Vite 构建作为质量门禁：

```bash
cd frontend
npm run build
```

GitHub Actions 的 `CI` 工作流会在每次 push / PR 时自动运行上述检查。

## 配置与数据目录

默认配置位于 `backend/src/main/resources/application.yml`；开发时可通过环境变量覆盖常用项：

```bash
WORKMAP_DATA_DIR=./data \
WORKMAP_PORT=8080 \
mvn spring-boot:run
```

完整配置项、部署方式与数据目录说明见 [deployment.md](deployment.md)。

## 重置管理员密码

本地救场模式：

```bash
java -jar backend/target/workmap.jar --reset-admin
```

- 不绑定 HTTP 端口，不会与正在运行的服务冲突；
- 直连主库重置唯一管理员密码、重新启用账号并清空其全部会话；
- 新密码仅在终端明文打印一次，随后进程立即退出。

## 数据库迁移

- 迁移脚本位于 `backend/src/main/resources/db/migration/`，命名格式为 `V{version}__{desc}.sql`；
- 已应用的脚本会被记录 SHA-256，不能修改，只能新增下一版本；
- 新增迁移后请运行测试，并同步更新 `ApplicationSmokeTest` 中的核心表清单；
- 旧备份恢复时迁移器会自动补齐缺失版本。

## 代码约定

- **后端**：Java 21；保持 `controller / service / mapper / model` 分层；显式处理异常，不静默吞错；写操作注意乐观锁、权限、审计与 SSE 通知的一致性。
- **前端**：TypeScript strict，避免 `any`；沿用现有组件与样式变量；UI 改动需同时检查桌面端、移动端及 720p / 1080p / 2K / 4K 断点。
- **提交信息**：遵循 [Conventional Commits](https://www.conventionalcommits.org/)，详见 [CONTRIBUTING.md](../CONTRIBUTING.md)。
- **注释**：只解释“为什么这么写”（业务规则、兼容或取舍），不复述代码字面逻辑。

## 相关文档

- [功能特性](features.md)
- [架构设计](architecture.md)
- [部署与运维](deployment.md)
- [API 说明](api.md)
- [故障排查](troubleshooting.md)
