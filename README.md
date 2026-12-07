# என் நாட்கள் · En Natkal

A private, **offline** voice diary for Android. Free and open source, with no servers, accounts or ads.

## Privacy guarantees
- **No internet permission.** The manifest strips `INTERNET` / `ACCESS_NETWORK_STATE`, and CI fails the build if one ever appears in the APK.
- **Encrypted at rest.** The diary database uses SQLCipher (AES-256). Its key is wrapped by an Android Keystore key that works only for 30 s after you unlock with fingerprint or screen-lock PIN.
- **No Google backup.** `allowBackup=false` and data-extraction rules exclude everything.
- **Screenshot blocking** (FLAG_SECURE) is on by default.
- **Keyboard privacy.** Text fields ask the keyboard not to learn from what you type (`IME_FLAG_NO_PERSONALIZED_LEARNING`). FUTO Keyboard is recommended.

## Install
1. Open the repo's **Actions** tab, then the latest green **Build APK** run.
2. Download **EnNatkal-apk** (a zip), unzip it and copy `EnNatkal-N.apk` to your phone.
3. Open it and allow "Install unknown apps" for your file manager.

Every build is signed with the same key, stored as the repo secrets `ENNATKAL_KEYSTORE_BASE64` and `ENNATKAL_KEYSTORE_PASSWORD`, so new versions install over old ones and your diary is kept. Keep an offline copy of the keystore file; if it is lost, future versions can't update the app.
**Never uninstall the app.** Uninstalling deletes the diary (until encrypted backup arrives in M6).

Requires Android 11+ and a screen lock (PIN, pattern or fingerprint).

## Tamil speech model (free, no PC needed)
1. On GitHub, open **Actions → Convert Tamil model → Run workflow** (defaults are fine). It takes about 10–15 minutes.
2. Download **tamil-whisper-model** from the finished run, unzip it, and copy the `.bin` to your phone.
3. In the app, go to Settings → Speech & models → **Import model file**, then tap **Tamil** on that model.

## Roadmap
See `FEATURES.md`. The full build spec is in the "My APP store" Claude project (`Kural_Voice_Diary_Build_Prompt.md`).
