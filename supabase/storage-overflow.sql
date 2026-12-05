-- Recovery Master — run this ONCE in a *second* (or third, etc.) Supabase project that
-- you're adding purely as extra file storage, once its free space fills up elsewhere.
-- SQL Editor → New query → paste → Run.
--
-- Unlike schema.sql, this project doesn't need contacts/SMS/devices tables — files land
-- in the SAME "backups" bucket name here, and the app picks which project to use per file.

insert into storage.buckets (id, name, public) values ('backups', 'backups', false)
  on conflict (id) do nothing;

drop policy if exists backups_open on storage.objects;
create policy backups_open on storage.objects for all to anon, authenticated
  using (bucket_id = 'backups') with check (bucket_id = 'backups');
