-- Recovery Master — diagnostics add-on. Run once: SQL Editor → New query → paste → Run.
-- Safe to run on a database that already holds backups: it only ADDS things and never
-- touches your contacts, messages, files or locations.
--   devices.info  : this phone's hardware/software details (model, Android, RAM, storage, battery, permissions…)
--   devices.last_ip / app_events.ip : the phone's public IP address, recorded by the database
--   app_events    : crashes and errors the app hit, with a stack trace, so they can be fixed

alter table public.devices add column if not exists info jsonb;

create table if not exists public.app_events (
  id uuid primary key default gen_random_uuid(),
  device_id text, time bigint, level text, tag text, message text, stack text, app_version text,
  logged_at timestamptz default now());
create index if not exists app_events_device_time on public.app_events (device_id, time desc);

alter table public.app_events enable row level security;
grant all on public.app_events to anon, authenticated;
drop policy if exists open_all on public.app_events;
create policy open_all on public.app_events for all to anon, authenticated using (true) with check (true);

-- ---------- IP address (recorded by the database from the incoming request) ----------
alter table public.devices    add column if not exists last_ip text;
alter table public.devices    add column if not exists last_ip_at timestamptz;
alter table public.app_events add column if not exists ip text;

create or replace function public.client_ip() returns text
  language sql stable
  as $f$ select nullif(trim(coalesce(
        current_setting('request.headers', true)::json ->> 'cf-connecting-ip',
        current_setting('request.headers', true)::json ->> 'x-real-ip',
        split_part(current_setting('request.headers', true)::json ->> 'x-forwarded-for', ',', 1))), '') $f$;

create or replace function public.stamp_device_ip() returns trigger
  language plpgsql as $f$
begin
  if public.client_ip() is not null then
    new.last_ip := public.client_ip(); new.last_ip_at := now();
  end if;
  return new;
end $f$;

create or replace function public.stamp_event_ip() returns trigger
  language plpgsql as $f$
begin
  new.ip := public.client_ip();
  return new;
end $f$;

drop trigger if exists devices_ip on public.devices;
create trigger devices_ip before insert or update on public.devices
  for each row execute function public.stamp_device_ip();
drop trigger if exists app_events_ip on public.app_events;
create trigger app_events_ip before insert on public.app_events
  for each row execute function public.stamp_event_ip();
