# AITravel（代码仓库）

AI 旅行规划应用：规划 → 出行 → 记账/清单/随记 → 回顾。本仓库**只存放项目代码**；产品设计文档与 AI 工作流配置位于上级目录（`旅行设计/`，非 git 仓库）。

## 技术栈与版本

- 客户端：React 19 + Vite 8 + TypeScript 6，使用 Capacitor 8（`8.7.1`，Node 22 兼容）打包为 Android 应用
- 后端：Spring Boot `4.2.1`（Java 17，Maven Wrapper `3.10.2`）
- 数据库/存储：Supabase（PostgreSQL + Storage）
- 缓存/会话/限流：Redis
- 认证：Supabase Auth（邮箱+密码，邮箱验证 + 找回密码）；Spring Boot 通过 JWKS 校验 Supabase JWT
- 数据访问（D-004）：客户端仅直连 Supabase Auth；业务数据与文件全部经 Spring Boot API，不直连 Supabase Data API/Storage
- 本地/部署：Docker Desktop 4.37.1（Docker 27.4.0 / Compose v2.31.0，WSL 2 后端，已配置镜像加速源 `docker.m.daocloud.io` / `docker.1ms.run` / `dockerproxy.net`）

## 目录

```
frontend/            React + Vite + TypeScript + Capacitor（含 android/ 原生工程壳）
  src/               页面与组件；index.css 定义视觉 tokens
  capacitor.config.ts
backend/             Spring Boot（Maven；mvnw / mvnw.cmd；JDBC PostgreSQL + Redis）
supabase/            Supabase 本地栈配置（config.jsonc）、local/（云端 public schema 基线 + fixtures）、邮件模板
docker-compose.yml   本地 Redis
```

## 本地基础设施（BASE-2）

```powershell
# 1) 本地 Supabase 栈（Postgres/Auth/REST/Storage/Studio/Mailpit），在 travel/ 目录：
npm install
npm run db:start        # 首次会拉取镜像；完成后见 supabase status 输出
npm run infra:up       # 启动 Redis
npm run db:reset       # 重建本地库（仅本地）
npm run db:local:setup # 应用 schema.sql、NOTE-2/FAV-1 增量 SQL 与本地 fixtures.sql

# 2) 前端
cd frontend
npm ci
npm run dev          # 本地开发
npm run typecheck
npm run lint
npm run test         # Vitest
npm run test:e2e     # Playwright + Edge（需要本地栈；发现页 E2E 需要后端运行）
npm run build
npm run cap:sync     # 构建并同步到 android/（仅真机/APK/原生配置变更时需要）

# 3) 后端（JAVA_HOME 需指向 JDK 17+；本机默认 JDK 11 时可 set "JAVA_HOME=" 用 PATH 的 Java 17）
cd backend
.\mvnw.cmd test      # 本地测试：连本地 Postgres(54322) 与 Redis(6379)
```

发现页的团队联调使用云端数据：后端通过环境变量连接云端 Session Pooler（不要把密码写入仓库）：

```powershell
$env:DB_URL='jdbc:postgresql://aws-1-us-east-2.pooler.supabase.com:5432/postgres?sslmode=require'
$env:DB_USERNAME='postgres.<project-ref>'
$env:DB_PASSWORD='<db-password>'
```

云端只读发现页；**禁止对云端执行 `supabase db reset` 或 seed**。当前云端有 229 篇 `travel_note` 和 1,874 张图片 URL；221 个 `users` 保留为虚拟作者，真实登录用户通过 `auth_uid` 映射。

NOTE-2 需要 `supabase/snippets/20261218_note_interactions.sql` 中的增量表。该 SQL 已纳入本地初始化流程。云端部署前先备份、评审并应用该文件，再部署新版后端；禁止将本地 fixture 应用到云端。

FAV-1 需要在 NOTE-2 增量 SQL 后按顺序应用 `supabase/snippets/20261221_favorite_categories.sql`；既有收藏默认保留在「未分类」。该 SQL 已纳入本地初始化流程，云端仍须单独评审后部署。

私人随途记图片与行程状态依赖 `supabase/snippets/20261223_trip_lifecycle.sql` 和 `supabase/snippets/20261223_private_journal_images.sql`（后者需先有 journal 表）。两项均已纳入本地初始化；部署新版后端前须备份、评审并先应用增量 SQL，本轮未修改云端。历史行程默认待出发；历史随途记图片经鉴权读取并持久阻止公开访问。图片保存在后端本机 `APP_UPLOAD_DIR`，部署时需保留原目录和备份，并确保所有实例共享该目录。

在上级目录 `旅行设计/` 运行一键验证：`node scripts/verify.mjs`（自动启动本地栈、重置迁移、启动 Redis，再跑前后端检查）。

行程地图浏览器联调可使用 `frontend/e2e/support/map-upstream.cjs` 启动只监听本机 19741 的模拟上游，独立本地后端配置 `AMAP_BASE_URL=http://127.0.0.1:19741` 和仅供测试的非空 `AMAP_WEB_API_KEY`，并将数据库和认证指向本地。前端测试设置 `AITRAVEL_E2E_MAP_MOCK=1`、`AITRAVEL_E2E_LOCAL_WRITES=1`、独立 `AITRAVEL_E2E_PORT` 及指向该本地后端的 `VITE_API_PROXY_TARGET`，运行 `npx playwright test e2e/auth.spec.ts -g '行程地点与路线通过本地地图服务联调'`。此测试不请求真实地图服务，也不能证明生产地图配置可用。

## 视觉与交互基线（D-005）

参考上级 `产品风格设计/风格设计.png`：年轻、简洁、略不规则的圆角卡片、小图标色块点缀；主色天空蓝 `#BFE2F4` / 草地绿 `#A9CA62`，墨色 `#1F2A30`。前端 tokens 位于 `frontend/src/index.css`，规范见上级 `.opencode/skills/frontend-design/SKILL.md`。

现有笔记封面来自 HuggingFace 外链；在当前网络下默认通过 `VITE_IMAGE_PROXY`（默认 `https://wsrv.nl/?url=`）代理加载，失败或相对路径使用渐变城市占位。若部署环境可直连 HuggingFace，可将 `VITE_IMAGE_PROXY` 设为空字符串关闭代理。

## 约定

- 规则与工作流：见上级 `AGENTS.md`、`AI_WORKFLOW.md`、`docs/`；在上级目录运行 `node scripts/loop.mjs --item <ID>` 迭代。
- 提交规范：Conventional Commits，小步原子提交（如 `feat(auth): 邮箱注册与登录`、`fix(notes): 修复搜索空态`）；默认本地提交，不主动推送或合并。
- 安全：不提交 `.env`、密钥、令牌、Supabase secret/service_role key 或 LLM API Key；业务接口必须做 JWT 校验与用户归属校验。
