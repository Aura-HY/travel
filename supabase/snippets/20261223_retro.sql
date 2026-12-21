-- RETRO-1 行程回顾（本地迁移；云端未执行）。
create table if not exists public.retros (
    trip_id bigint primary key references public.trips (id) on delete cascade,
    user_id bigint not null references public.users (id),
    content text not null,
    stats jsonb not null default '{}'::jsonb,
    selected_entries jsonb not null default '[]'::jsonb,
    source_fingerprint text not null,
    generated_at timestamptz not null default now()
);

alter table public.retros enable row level security;
revoke all on public.retros from public, anon, authenticated;
grant select, insert, update, delete on public.retros to service_role;
