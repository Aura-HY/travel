-- Keep a durable deny list for historical files, even after their journal entry is deleted.
begin;
lock table public.journal_images in share row exclusive mode;
create table if not exists public.private_journal_image_urls (image_url text primary key);
alter table public.private_journal_image_urls enable row level security;
revoke all on public.private_journal_image_urls from public, anon, authenticated;
grant select, insert on public.private_journal_image_urls to service_role;
insert into public.private_journal_image_urls (image_url)
select distinct lower(image_url) from public.journal_images
where lower(image_url) like '/api/uploads/%'
on conflict do nothing;

create or replace function public.remember_private_journal_image() returns trigger
language plpgsql set search_path = public as $$
begin
  if lower(new.image_url) like '/api/uploads/%' then
    insert into public.private_journal_image_urls (image_url) values (lower(new.image_url)) on conflict do nothing;
  end if;
  return new;
end $$;
drop trigger if exists remember_private_journal_image on public.journal_images;
create trigger remember_private_journal_image after insert or update of image_url on public.journal_images
for each row execute function public.remember_private_journal_image();
commit;
