-- Recovery Master — run this ONCE in your ORIGINAL (primary) Supabase project, the one
-- that already holds your contacts/SMS/files. Safe on a database with real data: it only
-- adds a column. SQL Editor → New query → paste → Run.
--
-- Records which Supabase project a file's bytes actually live in (your primary project,
-- or an overflow one added once the primary's free storage filled up), so restoring a
-- file downloads it from the right place.

alter table public.files add column if not exists storage_project text;
