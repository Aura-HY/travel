-- PLAN-3 行程保存：主表 + 引用表 + 行程内容 jsonb（本地迁移，云端应用前需评审与备份）。
-- 说明：`content` 保存 {destination, days, transport, tips, dayPlans:[{day,items:[{title,detail,noteId}]}]}。
create table if not exists public.trips (
    id bigint generated always as identity primary key,
    user_id bigint not null references public.users (id),
    dedupe_key text not null,
    title text not null,
    destination text not null,
    days integer not null check (days between 1 and 7),
    transport text not null,
    content jsonb not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint trips_owner_dedupe_unique unique (user_id, dedupe_key)
);

create index if not exists trips_owner_updated_idx
    on public.trips (user_id, updated_at desc, id desc);

create table if not exists public.trip_sources (
    trip_id bigint not null references public.trips (id) on delete cascade,
    note_id bigint not null,
    title text not null,
    city text,
    primary key (trip_id, note_id)
);

create index if not exists trip_sources_note_idx
    on public.trip_sources (note_id);

alter table public.trips enable row level security;
alter table public.trip_sources enable row level security;
revoke all on public.trips, public.trip_sources from public, anon, authenticated;
revoke all on sequence public.trips_id_seq from public, anon, authenticated;
grant select, insert, update, delete on public.trips, public.trip_sources to service_role;
grant usage, select on sequence public.trips_id_seq to service_role;
