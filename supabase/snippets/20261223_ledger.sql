-- BOOK-1 记账与预算（本地迁移；云端未执行）。删除行程时账本条目保留（trip_id 置空）。
create table if not exists public.ledger_entries (
    id bigint generated always as identity primary key,
    user_id bigint not null references public.users (id),
    trip_id bigint references public.trips (id) on delete set null,
    amount numeric(12,2) not null default 0,
    category text not null default '其他',
    note text not null default '',
    occurred_on date not null default current_date,
    confirmed boolean not null default true,
    created_at timestamptz not null default now()
);

create index if not exists ledger_entries_owner_trip_idx
    on public.ledger_entries (user_id, trip_id, occurred_on desc, id desc);

create table if not exists public.trip_budgets (
    trip_id bigint primary key references public.trips (id) on delete cascade,
    user_id bigint not null references public.users (id),
    amount numeric(12,2) not null default 0,
    updated_at timestamptz not null default now()
);

alter table public.ledger_entries enable row level security;
alter table public.trip_budgets enable row level security;
revoke all on public.ledger_entries, public.trip_budgets from public, anon, authenticated;
revoke all on sequence public.ledger_entries_id_seq from public, anon, authenticated;
grant select, insert, update, delete on public.ledger_entries, public.trip_budgets to service_role;
grant usage, select on sequence public.ledger_entries_id_seq to service_role;
