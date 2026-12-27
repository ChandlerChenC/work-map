# WorkMap

**轻量级扁平化工作管理系统 · 用思维导图替代多级报表**

[![CI](https://github.com/ChandlerChenC/work-map/actions/workflows/ci.yml/badge.svg?branch=master)](https://github.com/ChandlerChenC/work-map/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
![Java](https://img.shields.io/badge/Java-21-orange.svg)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.4-6DB33F.svg)
![React](https://img.shields.io/badge/React-19-61DAFB.svg)
![SQLite](https://img.shields.io/badge/SQLite-3-003B57.svg)

WorkMap 面向中小研发团队，围绕 **团队 → 版本 → 成员 → 任务** 提供直观的任务可视化与进度追踪。系统零外部数据库、零中间件、免 Docker，前后端打包为**单个可执行 JAR**，运行仅需 Java 21。

[功能特性](docs/features.md) · [架构设计](docs/architecture.md) · [本地开发](docs/development.md) · [部署运维](docs/deployment.md) · [API 说明](docs/api.md) · [故障排查](docs/troubleshooting.md) · [更新日志](CHANGELOG.md)

![WorkMap 桌面端思维导图工作台](docs/assets/workspace.png)

## 核心特性

- **思维导图工作台**：版本节点直接展开成员与任务，支持状态色、进度条、最新备注、搜索定位与 Fly-to；多人任务按成员分支展示。
- **多负责人协作**：同一任务可派给多名开发，成员独立维护进度、状态与备注；未取消成员全员完成才视为任务完成。
- **验收时间与延期治理**：首次验收锁定、主管可调整、临期/紧急/超期分级预警；支持负责人或主管申请延期，记录原因与次数，延期任务永久标红并保留完整变更历史。
- **权限与团队治理**：管理员与员工双轨隔离，作用域 RBAC 支持跨团队角色；账号等级区分主管/普通员工，主管建队受系统开关控制，管理员可建队并指定或调整主管。
- **版本结转与复盘**：每团队唯一默认版本、归档只读、跨版本链式结转与血缘追踪；版本复盘支持阻塞清单、结转排行与 Markdown / CSV / PNG 导出。
- **实时协同与通知**：SSE 实时推送、站内通知中心、改派转出常驻提示、跨团队「我的待办」。
- **独立管理后台**：系统概览、员工与邀请、孤儿团队交接、备份上传校验与无重启热恢复、系统配置、只读审计日志。
- **响应式与可定制**：适配 720p / 1080p / 2K / 4K 与移动端；系统标题可配置，默认 `WorkMap`。
- **可靠运维**：SQLite WAL + 单写连接、自定义版本化迁移器、每日自动备份、Log4j2 按天/按大小切割、`--reset-admin` 本地救场。

完整功能清单与边界说明见 [docs/features.md](docs/features.md)。

## 界面预览

<table>
  <tr>
    <td width="72%">
      <img src="docs/assets/deadline-drawer.png" alt="任务抽屉：验收时间、延期申请与历史" />
      <p align="center"><sub>任务抽屉：验收时间、延期申请与历史</sub></p>
    </td>
    <td width="28%">
      <img src="docs/assets/mobile.png" alt="移动端任务列表" />
      <p align="center"><sub>移动端任务列表</sub></p>
    </td>
  </tr>
</table>

## 技术栈

| 层级 | 选型 |
|---|---|
| 后端 | Java 21、Spring Boot 3.4、Spring MVC、`JdbcClient`、Log4j2 |
| 数据库 | SQLite（WAL、单写连接、HikariCP） |
| 前端 | React 19、TypeScript、Vite 6、`@xyflow/react` |
| 构建与部署 | Maven、npm；单个可执行 JAR，内嵌前端静态资源与 SQLite 驱动 |

## 快速开始

### 环境要求

- JDK 21+
- Maven 3.9+
- Node.js 20+ / npm（仅构建前端需要，运行时不需要）

### 构建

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
# 或使用本机 Maven 配置：mvn clean package -DskipTests
```

产物为 `backend/target/workmap.jar`（内嵌 Tomcat、SQLite 驱动与前端静态资源）。

### 运行

```bash
java -Xms64m -Xmx256m -jar backend/target/workmap.jar
```

- 首次启动后访问 `http://localhost:8080/`，会自动进入 `/setup` 创建唯一的系统管理员；提交后初始化入口永久锁定。
- 管理员登录后进入 `/admin`，员工登录后进入思维导图工作台。
- 默认数据目录为运行目录下的 `./data/`，可通过 `WORKMAP_DATA_DIR` 修改。

### 本地开发

```bash
# 终端 1：后端（8080）
cd backend
mvn spring-boot:run

# 终端 2：前端（5173，/api 代理到 8080）
cd frontend
npm install
npm run dev
```

更多说明见 [docs/development.md](docs/development.md)。

## 文档

| 文档 | 内容 |
|---|---|
| [功能特性](docs/features.md) | 完整功能清单、V1/V3 增强、验收规则与一期边界 |
| [架构设计](docs/architecture.md) | 工程结构、数据模型、迁移器、SQLite 可靠性、热恢复、SSE、并发与安全 |
| [本地开发](docs/development.md) | 环境、前后端联调、构建、测试、迁移与代码约定 |
| [部署运维](docs/deployment.md) | 配置项、数据目录、systemd / WinSW、反向代理、升级、备份恢复 |
| [API 说明](docs/api.md) | 请求约定、统一错误体、接口分组、验收/延期接口 |
| [故障排查](docs/troubleshooting.md) | 启动、登录、备份恢复、代理、HTTPS、验收功能等常见问题 |
| [贡献指南](CONTRIBUTING.md) | 开发流程、提交规范、PR 要求 |
| [安全策略](SECURITY.md) | 支持版本与漏洞私密报告渠道 |
| [行为准则](CODE_OF_CONDUCT.md) | 社区行为规范 |
| [更新日志](CHANGELOG.md) | 版本变更记录 |

## 参与贡献

欢迎提交 Issue 和 Pull Request！提交前请阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，并遵守 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)。

```bash
# 必跑检查
mvn -B -f backend/pom.xml test
cd frontend && npm run build
```

安全漏洞请勿公开提交，使用 [私密漏洞报告](https://github.com/ChandlerChenC/work-map/security/advisories/new) 或阅读 [SECURITY.md](SECURITY.md)。

## 许可证

本项目采用 [MIT License](LICENSE) 开源。

Copyright (c) 2026 Chandler Chen
