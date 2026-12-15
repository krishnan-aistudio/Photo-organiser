# Google Drive backup

Optional backup of chosen Smart Categories and albums to the user's own Google Drive.

## What it does

- **Settings → Google Drive backup → Sign in with Google.** Google's own dialog picks the account
  and asks for one permission: *see, edit, create and delete only the specific Google Drive files
  you use with this app* (`https://www.googleapis.com/auth/drive.file`). The app can't see any
  other file in the user's Drive.
- **Categories to back up** opens a picker with the Smart Categories (top-level photo categories)
  and the user's own albums.
- The photos in each chosen category or album are uploaded to `My Drive/Gallery Organiser/<name>/`,
  one folder per category or album. A photo in two chosen categories is uploaded to both folders.
- **Photos only.** Category lists and other app data are not uploaded.
- New photos are picked up by a daily `BackupWorker` (WorkManager), and immediately with
  **Back up now**. Edited photos replace their earlier copy. Wi-Fi only by default; *Only while
  charging* is optional. A progress notification shows while it runs; **Stop** cancels it.
- If a folder is deleted in Drive, it is created again and its photos are uploaded again.
- **Sign out** cancels the backup jobs, revokes the app's Drive access and forgets the choices on
  the phone. Files already in Drive stay.
- Android hands the app photos without GPS location tags (the app doesn't hold
  `ACCESS_MEDIA_LOCATION`), so the Drive copies have no location.

Code: `app/src/main/java/com/promptphotos/app/backup/` (`DriveAuth`, `DriveClient`, `BackupWorker`,
`BackupStore`, `BackupPlan`, `BackupModel`) and `ui/screens/BackupScreens.kt`. Rules are unit-tested
in `DriveBackupTest`.

The app keeps on the phone: the account email, the choices, Drive folder ids and a log of uploaded
files (`files/drive_backup_log.tsv`). Access tokens are held by Google Play services, never by the
app. There is no server of ours.

## Setup you must do before sign-in works

Sign-in fails until the app is registered with Google. No client ID or secret goes into the code:
Google Play services recognises the app by its **package name and signing certificate**. These
steps need your own Google account, so only you can do them.

1. **Google Cloud project.** At https://console.cloud.google.com create a project (e.g.
   "Gallery Organiser").
2. **Enable the Google Drive API.** APIs & Services → Library → *Google Drive API* → Enable.
3. **Consent screen** (Google Auth Platform):
   - *Branding*: app name, user support email, logo (optional), app home page, a **public URL of
     the privacy policy** (host `PRIVACY_POLICY.md`, e.g. on GitHub Pages), authorised domain, and
     developer contact email.
   - *Audience*: **External**. While it is in *Testing*, only the test users you add (up to 100)
     can sign in: add your own Gmail address to try it.
   - *Data access*: add the scope `.../auth/drive.file`. It is a non-sensitive scope, so no
     restricted-scope security assessment is needed. Google still verifies the app's branding
     (name, logo, domain) when you publish it to production.
4. **Your own signing key.** Release builds currently use the debug key committed in the repo.
   Make your own and keep it out of Git:
   ```sh
   keytool -genkeypair -v -keystore release.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
   Then create `keystore.properties` in the project root (ignored by Git):
   ```properties
   storeFile=/absolute/path/to/release.jks
   storePassword=...
   keyAlias=upload
   keyPassword=...
   ```
   When this file exists, release builds are signed with that key; otherwise they fall back to the
   debug key. On GitHub Actions, store these as repository secrets instead of committing them.
   Note: a build signed with a new key can't install over one signed with the debug key; uninstall
   the old one first.
5. **Android OAuth clients.** Google Auth Platform → Clients → Create client → *Android*, with
   package name `com.promptphotos.app` and the SHA-1 of each certificate that signs builds people
   install. Get a SHA-1 with
   `keytool -list -v -keystore release.jks -alias upload`.
   Make one client for each of:
   - your release (upload) key;
   - the **Play App Signing** key, if you publish on Google Play (Play Console → Test and release →
     App integrity → App signing key certificate → SHA-1);
   - optionally the debug key (`keytool -list -v -keystore app/debug.keystore -alias androiddebugkey -storepass android`)
     for testing debug builds.
   No Web client ID is needed: the app doesn't sign users into a server.
6. **Publish** the consent screen (Audience → Publish app) when you release, so any Google user can
   sign in, not just test users.

Never paste keys, passwords or client secrets into chat, issues or commits.
