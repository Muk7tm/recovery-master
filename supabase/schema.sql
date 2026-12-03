-- Recovery Master — run this once in Supabase: SQL Editor → paste all → Run.
-- It creates the tables, the security policies (each account only sees its own data),
-- and the private storage bucket for files.

-- ---------- tables ----------
create table if not exists public.devices (
  owner uuid not null default auth.uid(),
  device_id text not null,
  model text,
  android_version text,
  last_seen timestamptz,
  last_backup timestamptz,
  last_lat double precision,
  last_lng double precision,
  last_accuracy double precision,
  last_location_time bigint,
  counts jsonb,
  primary key (owner, device_id)
);

create table if not exists public.contacts (
  owner uuid not null default auth.uid(),
  device_id text not null,
  contact_id text not null,
  name text,
  phones jsonb,
  emails jsonb,
  primary key (owner, device_id, contact_id)
);

create table if not exists public.sms (
  owner uuid not null default auth.uid(),
  device_id text not null,
  msg_id text not null,
  address text,
  contact_name text,
  body text,
  date bigint,
  date_sent bigint,
  type int,
  direction text,
  read boolean,
  primary key (owner, device_id, msg_id)
);

create table if not exists public.files (
  owner uuid not null default auth.uid(),
  device_id text not null,
  item_key text not null,
  kind text,
  name text,
  relative_path text,
  size bigint,
  modified bigint,
  date_taken bigint,
  mime text,
  fingerprint text,
  storage_path text,
  uploaded_at timestamptz default now(),
  primary key (owner, device_id, item_key)
);

create table if not exists public.locations (
  id uuid primary key default gen_random_uuid(),
  owner uuid not null default auth.uid(),
  device_id text,
  lat double precision,
  lng double precision,
  accuracy double precision,
  time bigint,
  logged_at timestamptz default now()
);

-- ---------- access: each signed-in account only its own rows ----------
alter table public.devices  enable row level security;
alter table public.contacts enable row level security;
alter table public.sms      enable row level security;
alter table public.files    enable row level security;
alter table public.locations enable row level security;

grant all on public.devices, public.contacts, public.sms, public.files, public.locations to authenticated;

do $$
declare t text;
begin
  foreach t in array array['devices','contacts','sms','files','locations'] loop
    execute format('drop policy if exists own_rows on public.%I', t);
    execute format(
      'create policy own_rows on public.%I for all to authenticated using (owner = auth.uid()) with check (owner = auth.uid())', t);
  end loop;
end $$;

-- ---------- storage: private bucket, files namespaced by the account id ----------
insert into storage.buckets (id, name, public)
values ('backups', 'backups', false)
on conflict (id) do nothing;

drop policy if exists backups_own on storage.objects;
create policy backups_own on storage.objects for all to authenticated
  using (bucket_id = 'backups' and (storage.foldername(name))[1] = auth.uid()::text)
  with check (bucket_id = 'backups' and (storage.foldername(name))[1] = auth.uid()::text);
