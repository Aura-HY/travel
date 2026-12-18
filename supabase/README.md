# Supabase（本地开发栈 + 迁移/种子）

本目录存放 AITravel 的 Supabase **本地开发栈配置**、数据库迁移与种子数据；提交到 git。含密钥的文件（`functions/.env` 等）与 `.temp/` 不提交。

## 本地命令（在 `travel/` 目录执行）

```powershell
npm run db:start    # supabase start：启动本地栈（DB/Auth/REST/Storage/Studio/Mailpit 等）
npm run db:status   # supabase status：查看 URL 与本地 key
npm run db:reset    # supabase db reset：重建库并应用 migrations + seed（可重复）
npm run db:stop     # supabase stop：停止本地栈
npm run infra:up    # docker compose up -d --wait：启动 Redis
npm run infra:down  # docker compose down：停止 Redis
```

- 端口约定（本地）：API `54321`、DB `54322`、Studio `54323`、Mailpit 邮件捕获 `54324`、Redis `6379`。
- 本地默认账号：`postgres` / `postgres`（仅本地开发；云端凭据走环境变量）。
- 注册验证/找回密码邮件可在 Mailpit（`http://127.0.0.1:54324`）查看，邮件模板使用 6 位 OTP + 链接。

## 迁移与 seed

- `migrations/`：按时间戳命名的 SQL，**只新增不改旧文件**；同时适用于本地栈与云端 Supabase。
- `seed.sql`：本地开发种子数据（固定 UUID + upsert，可重复执行）。
- 验证：`npx supabase db reset` 连续两次应都成功且结果一致。

## 配置（`config.jsonc`）

- `project_id: "aitravel"`；`auth.site_url` 指向 Web 开发地址 `http://localhost:5173`；Redirect URLs 含 `localhost:5173/**` 与 `com.aitravel.app://**`（Capacitor 预留）。
- `auth.email.enable_confirmations: true`（注册需邮箱验证）；模板 `confirmation.html` / `recovery.html`（中文，含 `{{ .Token }}` 与 `{{ .ConfirmationURL }}`）。
- `auth.rate_limit.email_sent: 30`：本地放宽便于测试；云端 Free 内置邮件限 2 封/小时，最终演示前在云端 Dashboard 配置自定义 SMTP（见上级 `docs/DECISIONS.md` D-003/D-006）。

## 云端 Supabase

- 最终演示/部署使用云端项目；凭据只放环境变量（前端 URL + publishable key；后端 secret key + JWKS）。
- 迁移发布：`npx supabase db push`（或按上级文档流程），推送前先在本地 `db reset` 验证。
