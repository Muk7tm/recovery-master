-- Recovery Master — run this once in Supabase: SQL Editor → New query → paste all → Run.
-- Open setup for a single owner: no login and no backup key. The app (which has the
-- project's anon key built in) can read and write everything, and you see everything
-- in the Supabase dashboard. Each phone's data is grouped by its device_id.

-- Clean slate (safe before you have real data): removes earlier versions' tables.
drop table if exists public.devices, public.contacts, public.sms, public.files, public.locations, public.app_events cascade;
drop function if exists public.req_key();
drop policy if exists backups_own on storage.objects;
drop policy if exists backups_rw on storage.objects;

-- ---------- tables ----------
create table public.devices (
  device_id text primary key,
  model text, android_version text,
  last_seen timestamptz, last_backup timestamptz,
  last_lat double precision, last_lng double precision, last_accuracy double precision, last_location_time bigint,
  counts jsonb,
  info jsonb,   -- hardware/software details sent by the app (diagnostics)
  last_ip text, last_ip_at timestamptz);  -- public IP, stamped by the database

create table public.contacts (
  device_id text not null, contact_id text not null,
  name text, phones jsonb, emails jsonb, primary key (device_id, contact_id));

create table public.sms (
  device_id text not null, msg_id text not null,
  address text, contact_name text, body text,
  date bigint, date_sent bigint, type int, direction text, read boolean,
  primary key (device_id, msg_id));

create table public.files (
  device_id text not null, item_key text not null,
  kind text, name text, relative_path text, size bigint, modified bigint, date_taken bigint,
  mime text, fingerprint text, storage_path text, uploaded_at timestamptz default now(),
  storage_project text,  -- which entry in SupabaseConfig.PROJECTS this file's bytes live in
  primary key (device_id, item_key));

create table public.locations (
  id uuid primary key default gen_random_uuid(),
  device_id text, lat double precision, lng double precision,
  accuracy double precision, time bigint, logged_at timestamptz default now());

-- Crashes and errors the app hit, so they can be fixed in later versions.
create table public.app_events (
  id uuid primary key default gen_random_uuid(),
  device_id text, time bigint, level text, tag text, message text, stack text, app_version text, ip text,
  logged_at timestamptz default now());
create index app_events_device_time on public.app_events (device_id, time desc);

-- ---------- access: open to the app ----------
do $$
declare t text;
begin
  foreach t in array array['devices','contacts','sms','files','locations','app_events'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('grant all on public.%I to anon, authenticated', t);
    execute format('drop policy if exists open_all on public.%I', t);
    execute format('create policy open_all on public.%I for all to anon, authenticated using (true) with check (true)', t);
  end loop;
end $$;


-- ---------- IP address (recorded by the database from the incoming request) ----------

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

-- ---------- storage: the "backups" bucket, open to the app ----------
insert into storage.buckets (id, name, public) values ('backups', 'backups', false)
  on conflict (id) do nothing;

drop policy if exists backups_open on storage.objects;
create policy backups_open on storage.objects for all to anon, authenticated
  using (bucket_id = 'backups') with check (bucket_id = 'backups');
