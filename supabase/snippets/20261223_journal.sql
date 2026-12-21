-- JOURNAL-1 随途记（本地迁移；云端未执行）。
create table if not exists public.journal_entries (
    id bigint generated always as identity primary key,
    user_id bigint not null references public.users (id),
    trip_id bigint references public.trips (id) on delete set null,
    content text not null default '',
    occurred_at timestamptz not null default now(),
    location text,
    type text not null default '其他',
    elements jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists journal_entries_owner_time_idx
    on public.journal_entries (user_id, occurred_at desc, id desc);
create index if not exists journal_entries_owner_trip_idx
    on public.journal_entries (user_id, trip_id, occurred_at desc, id desc);

create table if not exists public.journal_images (
    id bigint generated always as identity primary key,
    entry_id bigint not null references public.journal_entries (id) on delete cascade,
    image_url text not null,
    sort_order integer not null default 0
);

create index if not exists journal_images_entry_idx on public.journal_images (entry_id, sort_order, id);

alter table public.journal_entries enable row level security;
alter table public.journal_images enable row level security;
revoke all on public.journal_entries, public.journal_images from public, anon, authenticated;
revoke all on sequence public.journal_entries_id_seq, public.journal_images_id_seq from public, anon, authenticated;
grant select, insert, update, delete on public.journal_entries, public.journal_images to service_role;
grant usage, select on sequence public.journal_entries_id_seq, public.journal_images_id_seq to service_role;
