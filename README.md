# Recovery Master

A personal Android backup app. It copies your phone's contacts, SMS messages, photos, videos, audio files, WhatsApp backup and media, and your phone's location into **your own [Supabase](https://supabase.com) project** (free, no credit card), so you can restore everything after a factory reset or check where your phone was last seen.

The database is **built into the app** — there is no connect screen and nothing to set up at launch. After you grant permissions once, it backs up on its own.

## What it backs up

| Item | How | Restored to |
|---|---|---|
| Contacts | Every name with all of its phone numbers and emails | Your phone's contacts (existing ones are skipped) |
| SMS messages | Every text message, received and sent, with the number, contact name, date and text | Your phone's messages, in the right conversations (duplicates skipped) |
| Photos, videos, audio | Everything in the phone's media library, including the SD card | The same folders (e.g. `DCIM/Camera`), with original dates |
| WhatsApp | The WhatsApp folder, read automatically via All files access: `Databases/` (WhatsApp's encrypted chat backup), `Backups/`, and `Media/` | The WhatsApp folder, so WhatsApp offers **Restore** |
| WhatsApp chats as text | WhatsApp › chat › ⋮ › More › Export chat › **Save to Recovery Master** | `Download/RecoveryMaster/WhatsApp chats/` |
| Location | Logged every time the app is opened | Shown under **Restore & find my phone**, and in the Supabase dashboard |

**No account to sign into.** On first launch the app makes a random 32-character **backup key** and uses it to sign itself into your Supabase project automatically. Your data is isolated by that key, and it can't be read or found without it. Save the key (the app offers to) — you type it in to restore after a reset. Lost it? It is also the login email prefix shown under Authentication in the Supabase dashboard.

## Limits

- **WhatsApp messages.** Android doesn't let any app read WhatsApp's live message database (unless rooted). This app backs up WhatsApp's **own** encrypted chat-backup file (`msgstore.db.crypt15`) instead; only WhatsApp can open it, with the same phone number (and your WhatsApp backup password/key if you set one). Before a backup, run WhatsApp › Settings › Chats › Chat backup › **Back up** so the file is current. Use **Export chat** for messages you can read yourself.
- **All files access.** This is what lets the app read the WhatsApp folder automatically. You turn it on once (the app opens the right settings screen). If you skip it, everything else still backs up; only the WhatsApp chat-backup file is left out.
- **SMS restore** needs Recovery Master to be the default SMS app for a few minutes (Android rule). The app guides you and reminds you to switch back.
- **Storage size.** Supabase's free tier includes about **1 GB** of file storage. Contacts, SMS and locations are tiny, but photos and videos are not — a phone full of media can exceed 1 GB, and uploads stop when the free limit is hit. Supabase has paid tiers if you need more; or keep All files access off and rely on your gallery for media.
- **Privacy.** Your data is protected by the backup key (your login) and the security policy. It is not end-to-end encrypted, so Supabase can technically access it.

## Setup (once, about 10 minutes)

### 1. Create your Supabase project
1. Go to <https://supabase.com> → sign in → **New project**. Choose a name and a strong database password (you won't need it again). No credit card.
2. When it's ready, open **SQL Editor** → **New query** → paste the whole of [`supabase/schema.sql`](supabase/schema.sql) → **Run**. This creates the tables, the security policy and the private `backups` storage bucket.
3. **Authentication → Sign In / Providers → Email**: turn **Confirm email OFF** and **Save**. (The app signs itself in with the backup key; there is no inbox to confirm from.)
4. **Project Settings → API**: copy the **Project URL** and the **anon public** key.

### 2. Build the app with your project baked in
**GitHub (works from your phone):**
1. In this repo: **Settings → Secrets and variables → Actions → New repository secret**. Add two:
   - `SUPABASE_URL` = your Project URL
   - `SUPABASE_ANON_KEY` = your anon public key
2. **Actions → Build APK → Run workflow.** Download `recovery-master-apk` from the finished run and install it.
3. Optional secret `DEBUG_KEYSTORE_BASE64` (`base64 -w0 ~/.android/debug.keystore`) keeps the same signing key across builds so updates install over the old version.

**Android Studio:** open `app/src/main/java/com/recoverymaster/app/cloud/SupabaseConfig.kt`, paste your URL and anon key into the two constants, then Run.

### 3. Use it
1. Install the APK (if Play Protect blocks it, see below).
2. Open it — it creates your backup key automatically and shows it. Tap **Share / save** and keep a copy somewhere off the phone.
3. **Allow** the permissions, then turn on **All files access** when it opens that screen. That's the last tap — it now backs up on its own.

### After a factory reset
1. Install the app (same build, or rebuild with the same secrets).
2. Open **Restore & find my phone** → under **Backup key**, paste your saved key → **Load**.
3. Pick your old phone → **Restore from this phone**. For SMS, accept the default-SMS-app prompt and switch back after. For WhatsApp, install WhatsApp first (don't open it), pick its folder, restore, then open WhatsApp and tap Restore.

## If installing is blocked

- **Google Play Protect: "App blocked".** Because the app is sideloaded and uses SMS + files, Play Protect blocks it. Open **Play Store → profile → Play Protect → gear → turn Scan apps off**, install, then turn it back on. (Or install over USB with `adb install`.)
- **Samsung "Auto Blocker":** Settings → Security and privacy → Auto Blocker → off while installing.
- **"Restricted setting" when allowing SMS or All files access:** Settings → Apps → Recovery Master → ⋮ → **Allow restricted settings**, then grant again.

## Using your backup without the app

In the Supabase dashboard (<https://supabase.com>, your project):
- **Table editor** → `contacts`, `sms`, `locations`: your data in tables you can filter and export to CSV.
- **Storage** → `backups`: your files, plus `readable/contacts.vcf` (import into Google Contacts) and `readable/messages.csv` (opens in Sheets/Excel). Each file has a Download button.
- Each account's rows and files are tagged with its user id (**Authentication** lists the accounts; the email prefix is your backup key).

## Project layout

```
app/src/main/java/com/recoverymaster/app/
  collect/   reads contacts, SMS, media, the WhatsApp folder, location
  data/      local database that remembers what is already backed up
  cloud/     Supabase REST client + the baked-in SupabaseConfig
  work/      background scan / upload / restore (survives closing the app)
  restore/   writes contacts, SMS, media and WhatsApp files back to the phone
  ui/        screens
supabase/    schema.sql — run once in your project's SQL editor
```

Requirements: Android 10 or newer.
