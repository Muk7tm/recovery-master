# Recovery Master

A personal Android backup app. It copies your phone's contacts, SMS messages, photos, videos, audio files, WhatsApp backup and media, and your phone's location into **your own Firebase cloud project**, so you can restore everything after a factory reset or check where your phone was last seen.

There is **no account or sign-in**. On first launch the app creates a **backup key** (32 letters and numbers, like `7K2M-…`). Your backup is stored under that key, and nobody can find or read it without the key. You can also open your data directly in a web browser, without the app (see [Using your backup without the app](#using-your-backup-without-the-app)).

## What it backs up

| Item | How | Restored to |
|---|---|---|
| Contacts | Every name with all of its phone numbers and emails | Your phone's contacts (existing ones are skipped) |
| SMS messages | Every text message, received and sent, with the number, contact name, date and text | Your phone's messages, in the right conversations (duplicates are skipped) |
| Photos, videos, audio | Everything in the phone's media library, including the SD card | The same folders (e.g. `DCIM/Camera`), with original dates |
| WhatsApp | The WhatsApp folder you pick: `Databases/` (WhatsApp's encrypted chat backup), `Backups/`, and `Media/` (all sent and received photos, videos, voice notes and documents) | The WhatsApp folder, so WhatsApp offers **Restore** when you set it up |
| WhatsApp chats as text | WhatsApp › chat › ⋮ › More › Export chat › **Save to Recovery Master** | `Download/RecoveryMaster/WhatsApp chats/` |
| Location | Logged every time the app is opened | Shown under **Restore & find my phone**, and in the Firebase console |

**Fully automatic.** After you turn on access once, there is nothing to tap. The moment permissions are granted the first backup starts, and every time you open the app after that it quietly uploads anything new. Each item is recorded in a local database so nothing is uploaded twice, and after a reinstall it checks the cloud first and skips what is already there.

To read the WhatsApp folder without asking you to pick it, the app uses Android's **All files access**. That is one toggle you flip once; the app opens the right settings screen for you.

## Limits

- **WhatsApp messages.** Android doesn't let any app read WhatsApp's live message database (unless the phone is rooted). This app backs up WhatsApp's **own** chat backup file (`msgstore.db.crypt14/15`) instead. That file is encrypted, so only WhatsApp can open it, with the same phone number. If you turned on WhatsApp's *end-to-end encrypted backup*, you also need that password or 64-digit key. Before each backup, tap WhatsApp › Settings › Chats › Chat backup › **Back up** so the file is current. Use **Export chat** if you want messages you can read yourself.
- **SMS restore needs a temporary switch.** Android only lets the *default SMS app* write messages. When you restore SMS, Android asks you to make Recovery Master the default SMS app. Allow it, let the restore finish, then tap **Open default apps** and set your normal messaging app back. Texts that arrive during those minutes are saved, but MMS (picture messages) that arrive then are only downloaded after you switch back. MMS are not included in the backup; plain SMS are.
- **"Restricted setting" message.** On some newer Android versions, apps installed from an APK are blocked from SMS permissions at first. If that happens, open Settings › Apps › Recovery Master › ⋮ (top right) › **Allow restricted settings**, then grant the permission again.
- **All files access.** This is what lets the app read the WhatsApp folder automatically. Apps from outside the Play Store that ask for it are flagged by Google, which is why you turn it on by hand once. If you skip it, everything else still backs up automatically; only the WhatsApp chat-backup file is left out (WhatsApp media already in your gallery is still saved).
- **Location.** It's recorded only when the app is opened. Google's *Find My Device* is still the best way to find a lost phone live.
- **Privacy.** Your backup is protected by the backup key and the security rules below: without the key it can't be found or read. Treat the key like a password. Anyone who has it *and* your project's `google-services.json` can read the backup. It is not end-to-end encrypted, so Google, which hosts Firebase, can technically access it.

## Setup (about 15 minutes)

### 1. Create your Firebase project
1. Go to <https://console.firebase.google.com> → **Add project**.
2. **Build › Firestore Database** → Create database (production mode).
3. **Build › Storage** → Get started. Cloud Storage needs the pay-as-you-go **Blaze** plan. It includes a free monthly allowance (about 5 GB), and you pay for anything above that. A phone with many videos can take tens of GB, so set a **budget alert** in Google Cloud billing.
4. **Important:** paste the rules from `firebase/firestore.rules` (Firestore › Rules) and `firebase/storage.rules` (Storage › Rules), then **Publish**. They only let someone in who knows the backup key, and they block listing the keys. Without them the app is refused (production mode), or everything is open to anyone (test mode).
5. **Project settings › Your apps › Add app › Android**, package name `com.recoverymaster.app` → download **google-services.json**.

### 2. Install the app and connect it
1. Install `RecoveryMaster.apk` (allow "install unknown apps" when Android asks).
2. Open it. The first screen is **Connect your cloud database**: tap **Choose google-services.json** and pick the file from step 1.5, or paste its contents. You only do this once (and once more after a factory reset).
3. Tap **Start new backup**. Your backup key appears on the home screen. Tap **Share / save** and keep a copy somewhere off the phone, e.g. email it to yourself.
4. **Allow the permissions** when asked (contacts, SMS, photos/media, location, notifications).
5. The app then opens **All files access**. Turn the toggle on for Recovery Master and tap back. That is the last step — the backup now runs on its own, and a notification shows its progress. There are no other buttons.

To stop backing up this phone, or to switch project: tap **Disconnect this phone** at the bottom. The cloud data stays.

### Building it yourself (optional)
- **GitHub:** Actions › **Build APK** › Run workflow, then download `recovery-master-apk` from the run page. Optional secrets: `GOOGLE_SERVICES_JSON` builds your project's connection into the APK; `DEBUG_KEYSTORE_BASE64` (the output of `base64 -w0 ~/.android/debug.keystore`) signs every build with the same key, so updates install over the old version.
- **Android Studio:** open the project and press Run. Putting `google-services.json` in `app/` builds the connection into the APK.

### After a factory reset
1. Install the app, connect the same `google-services.json`, then under **Already have a backup** type your backup key. Lost the key? See below: it's the folder name in the Firebase console.
2. **Restore & find my phone** → pick your old phone → **Restore from this phone**. If SMS is ticked, accept the "default SMS app" prompt, and switch back to your normal messaging app when it's done.
3. For WhatsApp: install WhatsApp first but **don't open it**. In the restore options, tick WhatsApp and pick `Android/media/com.whatsapp` (create a `WhatsApp` folder inside it if it's missing). Start the restore, then open WhatsApp, verify your number and tap **Restore**.

## If installing is blocked

- **Google Play Protect: "App blocked to protect your device".** Because the app is installed from a file (not the Play Store) and asks for SMS and files, Play Protect blocks it. It is your own app, so: open the **Play Store** › your profile picture › **Play Protect** › gear icon › turn **Scan apps** off, install the APK, then turn it back on. (Or install over USB with `adb install`, which isn't blocked.)
- **Samsung "Auto Blocker".** Settings › Security and privacy › **Auto Blocker** → off while you install, then back on.
- **"Restricted setting" when allowing SMS or All files access.** Settings › Apps › Recovery Master › **⋮** (top right) › **Allow restricted settings**, then grant it again.

## Using your backup without the app

Everything is readable in your browser at <https://console.firebase.google.com> → your project, signed in with your Google account. No backup key is needed there, because the console uses your Google login.

- **Firestore Database** › `backups` › *your backup key* › `devices` › *your phone*:
  - `contacts`: each contact with its numbers and emails
  - `sms`: each message with number, contact name, text, date and sent/received
  - `locations`: every recorded location (also `lastLocation` on the phone entry itself)
  - `files`: a list of every backed-up file and where it is stored
- **Storage** › `backups` › *your backup key* › `devices` › *your phone*:
  - `readable/contacts.vcf`: all contacts in one file. Import it at contacts.google.com › Import, or open it on any phone
  - `readable/messages.csv`: all SMS in one table, grouped by contact. Opens in Google Sheets or Excel
  - `image/`, `video/`, `audio/`, `whatsapp/`, `whatsapp_export/`: the files themselves. Click one › **Download**
- **Lost your backup key?** It is the name of the entry under Firestore › `backups`.
- **Downloading everything at once:** the Storage page in the Google Cloud console (console.cloud.google.com/storage) lets you select folders. Or use the `gsutil` / `gcloud storage cp -r` command-line tool.

## Project layout

```
app/src/main/java/com/recoverymaster/app/
  collect/   reads contacts, media, the WhatsApp folder, location
  data/      local database that remembers what is already backed up
  cloud/     Firebase Firestore + Storage
  work/      background scan / upload / restore (survives closing the app)
  restore/   writes contacts, media and WhatsApp files back to the phone
  ui/        screens
firebase/    security rules to paste into the Firebase console (tested with the Firebase emulator)
```

Requirements: Android 10 or newer.
