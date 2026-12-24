# Release signing

Release APKs are signed with a private key that is never committed. GitHub Actions reads it from
four repository secrets. Without them, the release APKs are built unsigned and nothing is published
to the Releases page.

## 1. Create the key (once, on your computer)

Needs Java (Android Studio includes it; `keytool` is in its `jbr/bin` folder).

```sh
keytool -genkeypair -v -keystore release.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Choose a strong password, answer the name questions (anything is fine), and keep `release.jks`
and the password somewhere safe, such as a password manager. **If you lose this key, installed
copies of the app can't be updated.**

## 2. Add the GitHub secrets

Turn the key into one line of text:

- macOS / Linux: `base64 -i release.jks | tr -d '\n' > release.b64`
- Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) > release.b64`

On GitHub open the repository → **Settings → Secrets and variables → Actions → New repository
secret** and add:

| Name | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | the contents of `release.b64` |
| `RELEASE_STORE_PASSWORD` | the keystore password |
| `RELEASE_KEY_ALIAS` | `upload` |
| `RELEASE_KEY_PASSWORD` | the key password (the same as the keystore password unless you chose another) |

Delete `release.b64` afterwards. The next push to `main` publishes signed APKs again.

## 3. Phones with the old build

Builds before this change were signed with a public debug key. Android won't install the new build
over them: uninstall the old app once, then install the new APK. Scan data on the phone is lost
with the uninstall and is rebuilt by the next scan.

## 4. Google sign-in (Drive backup)

Register the new key's SHA-1 as the Android OAuth client (docs/GOOGLE_DRIVE_BACKUP.md, step 5):

```sh
keytool -list -v -keystore release.jks -alias upload
```

Never register the old debug key's SHA-1 (D0:02:18:AF:…:20:97): it is public.

## Building a signed release on your own computer

Create `keystore.properties` in the project root (ignored by Git):

```properties
storeFile=/absolute/path/to/release.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

## App bundle (.aab) for Google Play

Play takes an app bundle instead of an APK. GitHub Actions makes a signed one on every push to
`main`, or by hand on any branch:

1. Open **Actions → Build APK → Run workflow**.
2. When the run is finished, open it and download **FrameSort-play-bundle** under *Artifacts*.
3. Unzip it and upload `FrameSort-<version code>.aab` in Play Console.

The version code is the run number, so every bundle is newer than the last one, as Play requires.

On your own computer, with `keystore.properties` from above, set `VERSION_CODE` to a number higher
than the last upload and run `gradle bundleRelease`. The file is
`app/build/outputs/bundle/release/app-release.aab`. In Android Studio the same is under
**Build → Generate Signed App Bundle or APK**.

With Play App Signing, this key is only the *upload* key and Google signs what users install. A copy
installed from Play therefore can't update one installed from the Releases page: uninstall that first.
