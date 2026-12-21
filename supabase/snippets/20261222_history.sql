-- HIST-1 规划会话历史与旅行偏好（本地迁移；云端未执行）。
create table if not exists public.chat_sessions (
    id bigint generated always as identity primary key,
    user_id bigint not null references public.users (id),
    title text not null,
    destination text,
    conditions jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists chat_sessions_owner_updated_idx
    on public.chat_sessions (user_id, updated_at desc, id desc);

create table if not exists public.chat_messages (
    id bigint generated always as identity primary key,
    session_id bigint not null references public.chat_sessions (id) on delete cascade,
    role text not null check (role in ('user', 'assistant')),
    content text not null,
    kind text,
    payload jsonb,
    created_at timestamptz not null default now()
);

create index if not exists chat_messages_session_idx
    on public.chat_messages (session_id, id);

create table if not exists public.travel_preferences (
    user_id bigint primary key references public.users (id) on delete cascade,
    content text not null default '',
    enabled boolean not null default false,
    updated_at timestamptz not null default now()
);

alter table public.chat_sessions enable row level security;
alter table public.chat_messages enable row level security;
alter table public.travel_preferences enable row level security;
revoke all on public.chat_sessions, public.chat_messages, public.travel_preferences from public, anon, authenticated;
revoke all on sequence public.chat_sessions_id_seq, public.chat_messages_id_seq from public, anon, authenticated;
grant select, insert, update, delete on public.chat_sessions, public.chat_messages, public.travel_preferences to service_role;
grant usage, select on sequence public.chat_sessions_id_seq, public.chat_messages_id_seq to service_role;
