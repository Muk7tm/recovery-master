# Recovery Master

A personal Android backup app. It copies your phone's contacts, SMS messages, photos, videos, audio files, WhatsApp backup and media, and your phone's location into **your own [Supabase](https://supabase.com) project** (free, no credit card), so you can restore everything after a factory reset or check where your phone was last seen.

The database is **built into the app** — there is no connect screen and nothing to set up at launch. After you grant permissions once, it backs up on its own: right away, again roughly every 15 minutes, and again every time the phone restarts — silently, with no notification.

## What it backs up

| Item | How | Restored to |
|---|---|---|
| Contacts | Every name with all of its phone numbers and emails | Your phone's contacts (existing ones are skipped) |
| Photos, videos, audio | Everything in the phone's media library, including the SD card. **Uploaded in this order: photos first, then videos, then everything else** (audio, WhatsApp files), so the most important things finish first if a backup takes a while or gets interrupted | The same folders (e.g. `DCIM/Camera`), with original dates |
| WhatsApp | The WhatsApp folder, read automatically via All files access: `Databases/` (WhatsApp's encrypted chat backup), `Backups/`, and `Media/` | The WhatsApp folder, so WhatsApp offers **Restore** |
| WhatsApp chats as text | WhatsApp › chat › ⋮ › More › Export chat › **Save to Recovery Master** | `Download/RecoveryMaster/WhatsApp chats/` |
| Location | Logged every time the app is opened, **and** every ~15 minutes / after every restart in the background, so it's findable even without opening the app once lost | Shown under **Restore & find my phone**, and in the Supabase dashboard |

## Backing up without opening the app

Once set up, the phone keeps itself backed up on its own:
- **Every ~15 minutes** (Android's shortest allowed interval for this), while it has a network connection.
- **Every time the phone restarts** — including resuming a backup that was cut off mid-upload by the restart itself; nothing already queued is lost (see below).
- **Every time you open the app**, as before.

If the phone restarts in the middle of a backup, nothing is lost: each file, contact and batch of messages is only marked "done" in the app's own local list *after* it's confirmed saved in Supabase, so anything interrupted just stays queued and is picked up again — by the restart-triggered check if it finishes starting up in time, and by the next 15-minute check either way.

**Letting it actually run on its own.** Besides the usual permissions, the app also asks once to be exempted from battery optimization (**Allowed to run unrestricted in the background**), because without it Android — and on some phones, the maker's own battery manager on top of Android — can delay, block, or kill this background work, including right after a restart. If you ever notice backups falling behind or the app not starting itself after a reboot:
- Check **Settings › Apps › Recovery Master › Battery** is set to **Unrestricted**.
- Some phone makers have a *second*, separate switch for this, outside of Android's own battery settings, and it isn't something this app can turn on for you:
  - **Samsung:** Settings › Apps › Recovery Master › turn off "Put app to sleep" / remove from "Sleeping apps", and Battery › Background usage limits › make sure it isn't listed.
  - **Xiaomi/MIUI:** Settings › Apps › Manage apps › Recovery Master › Autostart → **on**, and Battery saver → **No restrictions**.
  - **Oppo/Vivo/Realme:** Settings › Battery › find Recovery Master → allow "Auto-launch"/"Background activity" and set battery use to unrestricted.
  - **Huawei:** Settings › Apps › Recovery Master › Battery → turn off "Manage automatically" and allow auto-launch, secondary launch and running in background.
  - After changing any of these, reboot once to confirm the backup starts on its own.

Each check only uploads what's new, so most checks do nothing. Backups never show a notification. A very large backup (e.g. the first one, or after adding a lot of media) may take a while, since Android can stop an upload that runs too long in the background with no notice shown — but nothing is ever marked done until it's actually confirmed saved, so it just picks up again on the next ~15-minute check rather than losing anything; a huge media library completes gradually across several checks instead of all at once.

**Finding a lost phone.** Every ~15-minute check, and the one right after a restart, also reports the phone's current location and some diagnostics (see below) — not just location logged when you open the app. This is what makes "last known location" actually useful for a phone you no longer have: it keeps updating on its own for as long as the phone has a network connection and isn't powered off. The app asks once for **location "all the time"** (a separate, stricter permission from ordinary location) — without it, Android can block these background location reads once the app has been closed for a while. This still has real limits: it needs the phone to have signal, GPS/location turned on, and not be factory-reset or powered off by whoever has it; it isn't a substitute for Google's own Find My Device.

**No account, no password, no key.** The database is open to the app and to you in the Supabase dashboard. Each phone's data is grouped by a device id; after a factory reset you just pick your old phone from the list.

## More than one Supabase project (beating the 1 GB free storage limit)

The app can spread **files** (photos, videos, audio, WhatsApp) across more than one Supabase project, so you're not stuck at one project's free 1 GB once it fills up. Contacts, SMS, locations and diagnostics always stay in a single **primary** project — only file *storage* is split.

How it decides where a file goes: it keeps uploading to whichever project it last used, and only tries the next configured project if that one's Storage is actually full. Each file remembers which project it landed in, so restoring downloads it from the right place automatically — you don't have to track this yourself.

**To add another project** once your primary's Storage is getting full:
1. Create a new, separate Supabase project (free, no credit card, same as the first).
2. In it, run [`supabase/storage-overflow.sql`](supabase/storage-overflow.sql) once — just the storage bucket, since this project only ever holds file bytes.
3. Add its Project URL and anon key as a new entry at the end of `SupabaseConfig.PROJECTS` in `app/src/main/java/com/recoverymaster/app/cloud/SupabaseConfig.kt`, rebuild, and install.

⚠️ **Never remove or reorder an entry in `PROJECTS`** once it's been used — a file remembers its project by *position* in that list (first entry, second entry, …), not by name. Only ever add new ones at the end.

One-time setup for this feature itself, even if you never add a second project: run [`supabase/multi-storage.sql`](supabase/multi-storage.sql) once in your **primary** project (it just adds one column, and is safe on a database that already has real data in it) — **required**, not optional: without it, file backups stop working entirely, not just overflow to a second project.

## SMS messages (currently off)

SMS backup/restore is built but switched off, and no SMS permission is in the compiled app — Google Play Protect blocks installing a sideloaded app that asks for `READ_SMS`/`RECEIVE_SMS` unless its scanning is turned off first, and this app isn't going to ask that of you.

The code is still in the project (`collect/SmsCollector.kt`, `restore/SmsRestorer.kt`, `SmsRoleComponents.kt`), just not compiled in. To turn it back on later (e.g. once the app is signed and distributed in a way Play Protect doesn't flag):
1. In `config/Features.kt`, set `SMS_BACKUP = true`.
2. In `AndroidManifest.xml`, uncomment the two blocks marked "SMS (currently disabled, see Features.SMS_BACKUP)".

## Diagnostics (so later versions get better)

The app sends your own database some debugging information, which only you can read:
- **Phone details** (`devices.info`): make, model, Android version and security patch, CPU, RAM, free storage, screen, battery, network type, which permissions are on.
- **IP address**: the phone's public IP (as the internet sees it) is recorded by the database on every report (`devices.last_ip`, `app_events.ip`), plus the phone's local IP and mobile carrier in `devices.info`. This is network-level only: roughly which ISP and city, not a precise position.
- **Crashes and errors** (`app_events` table): what failed, when, and where in the code. If the phone is offline, they wait on the phone and are sent later.

Your contacts, message text, file names and files are never included, and phone numbers and e-mail addresses in error text are blanked. To enable it on an existing database, run [`supabase/telemetry.sql`](supabase/telemetry.sql) once (it only adds tables, it never touches your backups).

## Limits

- **WhatsApp messages.** Android doesn't let any app read WhatsApp's live message database (unless rooted). This app backs up WhatsApp's **own** encrypted chat-backup file (`msgstore.db.crypt15`) instead; only WhatsApp can open it, with the same phone number (and your WhatsApp backup password/key if you set one). Before a backup, run WhatsApp › Settings › Chats › Chat backup › **Back up** so the file is current. Use **Export chat** for messages you can read yourself.
- **All files access.** This is what lets the app read the WhatsApp folder automatically. You turn it on once (the app opens the right settings screen). If you skip it, everything else still backs up; only the WhatsApp chat-backup file is left out.
- **Timing.** Android batches background work to save battery, so the ~15-minute check can run a little late, and stops altogether in power-saving/"battery optimization" modes unless you exempt the app (Settings › Apps › Recovery Master › Battery).
- **Storage size.** Supabase's free tier includes about **1 GB** of file storage. Contacts, SMS and locations are tiny, but photos and videos are not — a phone full of media can exceed 1 GB, and uploads stop when the free limit is hit. Supabase has paid tiers if you need more; or keep All files access off and rely on your gallery for media.
- **Privacy.** The database is deliberately left open, because you are its only user. Anyone who gets the APK, or the anon key inside it, can read and change the backups, so **don't share the APK** or post `SupabaseConfig.kt` publicly. Nothing is end-to-end encrypted.

## Setup (once, about 10 minutes)

### 1. Create your Supabase project
1. Go to <https://supabase.com> → sign in → **New project**. Choose a name and a strong database password (you won't need it again). No credit card.
2. When it's ready, open **SQL Editor** → **New query** → paste the whole of [`supabase/schema.sql`](supabase/schema.sql) → **Run**. This creates the tables and the `backups` storage bucket, open to the app. (Running it again wipes the tables, so do it only once, before you have data.)
3. **Project Settings → API**: copy the **Project URL** and the **anon public** key.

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
2. Open it and **Allow** the permissions, then turn on **All files access** when it opens that screen. That's the last tap — it now backs up on its own.

### After a factory reset
1. Install the app (same build, or rebuild with the same secrets).
2. Open **Restore & find my phone**. Every phone that has ever backed up is listed.
3. Pick your old phone (the one *not* marked "this phone") → **Restore from this phone**. For SMS, accept the default-SMS-app prompt and switch back after. For WhatsApp, install WhatsApp first (don't open it), pick its folder, restore, then open WhatsApp and tap Restore.

## If installing is blocked

- **Google Play Protect: "App blocked".** Because the app is sideloaded and uses SMS + files, Play Protect blocks it. Open **Play Store → profile → Play Protect → gear → turn Scan apps off**, install, then turn it back on. (Or install over USB with `adb install`.)
- **Samsung "Auto Blocker":** Settings → Security and privacy → Auto Blocker → off while installing.
- **"Restricted setting" when allowing SMS or All files access:** Settings → Apps → Recovery Master → ⋮ → **Allow restricted settings**, then grant again.

## Using your backup without the app

In the Supabase dashboard (<https://supabase.com>, your project):
- **Table editor** → `contacts`, `sms`, `locations`: your data in tables you can filter and export to CSV.
- **Storage** → `backups`: your files, plus `readable/contacts.vcf` (import into Google Contacts) and `readable/messages.csv` (opens in Sheets/Excel). Each file has a Download button.
- Everything is grouped by `device_id` (one per phone; a factory-reset phone gets a new one). Files are in Storage under `backups/<device_id>/`.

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
