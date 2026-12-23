-- Existing saved trips are planned until their owner starts them.
alter table public.trips add column if not exists lifecycle_status text not null default 'planned';
alter table public.trips add column if not exists started_at timestamptz;
alter table public.trips add column if not exists ended_at timestamptz;
do $$ begin
  if not exists (select 1 from pg_constraint where conrelid = 'public.trips'::regclass and conname = 'trips_lifecycle_status_check') then
    alter table public.trips add constraint trips_lifecycle_status_check check (lifecycle_status in ('planned', 'active', 'ended'));
  end if;
end $$;
