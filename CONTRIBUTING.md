# 贡献指南

感谢你关注 WorkMap！欢迎通过 Issue 反馈问题、通过 Pull Request 提交改进，也欢迎完善文档和测试。

## 开发环境

| 工具 | 版本 |
|---|---|
| JDK | 21+ |
| Maven | 3.9+ |
| Node.js | 20+ |
| npm | 10+ |

本地启动与联调方式见 [docs/development.md](docs/development.md)。

## 提交 Issue

- 使用仓库的 Issue 模板，提供可复现步骤、环境信息与日志；
- 一个 Issue 聚焦一个问题；
- 安全漏洞请走 [SECURITY.md](SECURITY.md) 中的私密报告渠道，不要公开提交。

## 提交 Pull Request

1. 从最新 `master` 创建分支，建议命名为 `feat/xxx`、`fix/xxx` 或 `docs/xxx`；
2. 保持改动聚焦，避免在一个 PR 中混入无关重构或格式化；
3. 新增或修改业务逻辑时，同步更新测试与文档；
4. 提交前运行：

```bash
# 后端测试
mvn -B -f backend/pom.xml test

# 前端类型检查与构建
cd frontend
npm run build
```

5. 在 PR 描述中说明变更内容、验证方式与影响范围；UI 改动建议附截图。

## 提交信息规范

使用 [Conventional Commits](https://www.conventionalcommits.org/)：

```text
feat: 新增任务自定义排序
fix: 修复移动端任务卡片溢出
docs: 完善部署说明
refactor: 拆分导图投影逻辑
chore: 升级前端依赖
```

## 代码约定

- **后端**：Java 21，遵循现有分层（`controller` / `service` / `mapper` / `model`）；写操作使用 `JdbcClient` 命名参数 SQL，并显式处理异常；数据库变更必须新增 `V{n}__{desc}.sql` 迁移脚本，不修改已发布的迁移脚本。
- **前端**：TypeScript strict 模式，避免 `any`；沿用现有组件、样式变量与响应式断点；注释只解释业务原因或兼容取舍。
- **安全**：不要提交 `.env`、密钥、密码、个人数据或运行期数据库/备份；不要降低现有鉴权、CSRF、限流与权限校验。
- **依赖**：新增依赖前请说明必要性，并确认许可证与维护状态。

## 行为准则

参与本项目即表示同意遵守 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)。
