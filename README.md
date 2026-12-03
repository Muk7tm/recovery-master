# Recovery Master

A personal Android backup app. It copies your phone's contacts, SMS messages, photos, videos, audio files, WhatsApp backup and media, and your phone's location into **your own Firebase cloud project**, so you can restore everything after a factory reset or check where your phone was last seen.

## What it backs up

| Item | How | Restored to |
|---|---|---|
| Contacts | Every name with all of its phone numbers and emails | Your phone's contacts (existing ones are skipped) |
| SMS messages | Every text message, received and sent, with the number, contact name, date and text | Your phone's messages, in the right conversations (duplicates are skipped) |
| Photos, videos, audio | Everything in the phone's media library, including the SD card | The same folders (e.g. `DCIM/Camera`), with original dates |
| WhatsApp | The WhatsApp folder you pick: `Databases/` (WhatsApp's encrypted chat backup), `Backups/`, and `Media/` (all sent and received photos, videos, voice notes and documents) | The WhatsApp folder, so WhatsApp offers **Restore** when you set it up |
| WhatsApp chats as text | WhatsApp › chat › ⋮ › More › Export chat › **Save to Recovery Master** | `Download/RecoveryMaster/WhatsApp chats/` |
| Location | Logged every time the app is opened | Shown under **Restore & find my phone**, from any phone signed in to your account |

**How it remembers what's done:** the first time you open the app it asks for permissions and backs up everything. Each item is recorded in a local database, so nothing is uploaded twice. When you open the app later, it only sends new or changed items. You can turn this off in Settings. If you reinstall the app, it checks the cloud first and skips what is already there.

## Limits

- **WhatsApp messages.** Android doesn't let any app read WhatsApp's live message database (unless the phone is rooted). This app backs up WhatsApp's **own** chat backup file (`msgstore.db.crypt14/15`) instead. That file is encrypted, so only WhatsApp can open it, with the same phone number. If you turned on WhatsApp's *end-to-end encrypted backup*, you also need that password or 64-digit key. Before each backup, tap WhatsApp › Settings › Chats › Chat backup › **Back up** so the file is current. Use **Export chat** if you want messages you can read yourself.
- **SMS restore needs a temporary switch.** Android only lets the *default SMS app* write messages. When you restore SMS, Android asks you to make Recovery Master the default SMS app. Allow it, let the restore finish, then tap **Open default apps** and set your normal messaging app back. Texts that arrive during those minutes are saved, but MMS (picture messages) that arrive then are only downloaded after you switch back. MMS are not included in the backup; plain SMS are.
- **"Restricted setting" message.** On some newer Android versions, apps installed from an APK are blocked from SMS permissions at first. If that happens, open Settings › Apps › Recovery Master › ⋮ (top right) › **Allow restricted settings**, then grant the permission again.
- **Location.** It's recorded only when the app is opened. Google's *Find My Device* is still the best way to find a lost phone live.
- **Privacy.** Your data is protected by your Firebase login and the security rules below, but it is not end-to-end encrypted. Google, which hosts Firebase, can technically access it.

## Setup (about 15 minutes)

### 1. Create your Firebase project
1. Go to <https://console.firebase.google.com> → **Add project**.
2. **Build › Authentication** → Get started → enable **Email/Password**.
3. **Build › Firestore Database** → Create database (production mode).
4. **Build › Storage** → Get started. Cloud Storage needs the pay-as-you-go **Blaze** plan. It includes a free monthly allowance (about 5 GB), and you pay for anything above that. A phone with many videos can take tens of GB, so set a **budget alert** in Google Cloud billing.
5. Paste the rules from `firebase/firestore.rules` (Firestore › Rules) and `firebase/storage.rules` (Storage › Rules), then **Publish**. This makes sure only your own login can read your backup.
6. **Project settings › Your apps › Add app › Android**, package name `com.recoverymaster.app` → download **google-services.json**.

### 2. Build the app

**Option A: GitHub (works from your phone)**
1. In this repository on GitHub: Settings › Secrets and variables › Actions › **New repository secret**. Name it `GOOGLE_SERVICES_JSON` and paste the whole content of `google-services.json` as the value.
2. Actions › **Build APK** › Run workflow. When it finishes, download `recovery-master-apk` from the run page, unzip it and install `app-debug.apk` (allow "install unknown apps" when asked).
3. Optional: add a secret `DEBUG_KEYSTORE_BASE64` (the output of `base64 -w0 ~/.android/debug.keystore` from any computer with Android Studio). Every build is then signed with the same key, so updates install over the old version. Without it, uninstall the old version before installing a new build.

**Option B: Android Studio**
Put `google-services.json` in the `app/` folder, open the project and press Run.

### 3. Use it
1. Open the app → **Create account** (use an email and password you'll remember, because you'll need them after a reset).
2. Allow the permissions. The first backup starts right away, and a notification shows its progress.
3. Tap **Choose WhatsApp folder** → tap **Use this folder** → **Allow**.

### After a factory reset
1. Install the app and sign in with the same account.
2. **Restore & find my phone** → pick your old phone → **Restore from this phone**. If SMS is ticked, accept the "default SMS app" prompt, and switch back to your normal messaging app when it's done.
3. For WhatsApp: install WhatsApp first but **don't open it**. In the restore options, tick WhatsApp and pick `Android/media/com.whatsapp` (create a `WhatsApp` folder inside it if it's missing). Start the restore, then open WhatsApp, verify your number and tap **Restore**.

## Project layout

```
app/src/main/java/com/recoverymaster/app/
  collect/   reads contacts, media, the WhatsApp folder, location
  data/      local database that remembers what is already backed up
  cloud/     Firebase Firestore + Storage
  work/      background scan / upload / restore (survives closing the app)
  restore/   writes contacts, media and WhatsApp files back to the phone
  ui/        screens
firebase/    security rules to paste into the Firebase console
```

Requirements: Android 10 or newer.
