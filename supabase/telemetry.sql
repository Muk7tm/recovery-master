-- Recovery Master — diagnostics add-on. Run once: SQL Editor → New query → paste → Run.
-- Safe to run on a database that already holds backups: it only ADDS things and never
-- touches your contacts, messages, files or locations.
--   devices.info  : this phone's hardware/software details (model, Android, RAM, storage, battery, permissions…)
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
