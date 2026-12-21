-- LIST-1 行李清单（本地迁移；云端未执行）。
create table if not exists public.checklist_items (
    id bigint generated always as identity primary key,
    user_id bigint not null references public.users (id),
    trip_id bigint not null references public.trips (id) on delete cascade,
    category text not null,
    name text not null,
    quantity integer not null default 1 check (quantity between 1 and 99),
    checked boolean not null default false,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists checklist_items_owner_trip_idx
    on public.checklist_items (user_id, trip_id, category, id);
create unique index if not exists checklist_items_unique_name_idx
    on public.checklist_items (trip_id, category, lower(name));

alter table public.checklist_items enable row level security;
revoke all on public.checklist_items from public, anon, authenticated;
revoke all on sequence public.checklist_items_id_seq from public, anon, authenticated;
grant select, insert, update, delete on public.checklist_items to service_role;
grant usage, select on sequence public.checklist_items_id_seq to service_role;
