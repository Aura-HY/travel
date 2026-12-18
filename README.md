# AITravel（代码仓库）

AI 旅行规划应用：规划 → 出行 → 记账/清单/随记 → 回顾。本仓库**只存放项目代码**；产品设计文档与 AI 工作流配置位于上级目录（`旅行设计/`，非 git 仓库）。

## 技术栈

- 客户端：React + Vite + TypeScript，使用 Capacitor 打包为 Android 应用
- 后端：Spring Boot（Java，Maven）
- 数据库/存储：Supabase（PostgreSQL + Storage 等）
- 缓存/会话/限流：Redis
- 认证：JWT
- 本地/部署：Docker / docker compose

## 规划目录

```
frontend/            React + Vite + TypeScript + Capacitor
backend/             Spring Boot（Maven）
supabase/            数据库迁移 / SQL / seed
docker-compose.yml   本地依赖（Postgres/Supabase、Redis 等）
```

> 目前仓库仅完成初始化，工程代码将在 BASE-1 story 中创建；创建后请同步更新上级 `AGENTS.md` 与 `docs/ARCHITECTURE.md` 的命令与目录说明。

## 约定

- 规则与工作流：见上级 `AGENTS.md`、`AI_WORKFLOW.md`、`docs/`；在上级目录运行 `node scripts/verify.mjs` 验证、`node scripts/loop.mjs --item <ID>` 迭代。
- 提交规范：Conventional Commits，小步原子提交（如 `feat(auth): 邮箱注册与登录`、`fix(notes): 修复搜索空态`）；默认本地提交，不主动推送或合并。
- 安全：不提交 `.env`、密钥、令牌、Supabase service role key 或 LLM API Key；私有数据接口必须做用户归属校验。
