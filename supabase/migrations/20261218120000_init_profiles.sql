-- BASE-2 基线迁移：用户业务资料表（profile）。
-- 说明：
--   1. `id` 对应 Supabase Auth `auth.users.id`（sub）；AUTH-1 接入认证同步时再评估外键/触发器。
--   2. 启用 RLS 且默认不建 anon/authenticated 策略：业务数据只经 Spring Boot 访问（D-004）。
--   3. 迁移必须可重复应用于云端 Supabase 与本地 Supabase 栈。

create extension if not exists pgcrypto;

create table if not exists public.profiles (
  id uuid primary key,
  nickname varchar(24) not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint profiles_nickname_length check (char_length(nickname) between 1 and 24)
);

comment on table public.profiles is 'AITravel 用户业务资料（昵称等）；id 与 auth.users.id 对应，仅经后端访问';

alter table public.profiles enable row level security;

-- 纵深防御：anon/authenticated 不建任何策略（默认拒绝）；仅 service_role 显式授权。
grant select, insert, update, delete on table public.profiles to service_role;
