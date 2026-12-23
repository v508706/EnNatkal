# Changelog

## 0.3.4 — 24 Dec 2026
- Fix (from Bruce's crash report, OnePlus · Android 16): app closed on the Record screen with "Can only use lower 16 bits for requestCode". Cause: the biometric library pulled in an old Fragment library that rejects the permission launcher's request codes. Now pinned to a current Fragment version.
- Notification permission is asked only once; recording never depends on it.

## 0.3.3 — 23 Dec 2026
- Found why fixes weren't reaching the phone: the signing-key secrets were never set, so every build had a different temporary key and Android refused to install it as an update. The build now stops with a clear error unless the key secrets exist.
- Version number shown on the lock screen and in Settings, so you can see which build is installed.
- Recording length is now worked out in pure Kotlin from the AAC frames (no native media parser on the save path).
- Save steps leave a breadcrumb: if the app is ever killed mid-save (even by a native crash), the next launch shows "Closed during: …" in the crash report.

## 0.3.2 — 9 Dec 2026 (fix)
- Fix: Save (and "Keep" on a recovered recording) closed the app. Encryption finished, then the app tried to sync an already-closed file (SyncFailedException). Recordings left behind by this bug are offered again and now save correctly.
- Saving is now all-or-nothing: the encrypted file and the diary rows are written first; only then is the temporary recording deleted.
- If saving ever fails, the app shows the reason and keeps the recording instead of closing.

## 0.3.1 — 7 Dec 2026 (fix)
- Fix: app closed when tapping Record on some phones. Background services are now started safely; if the phone refuses "foreground" status, recording continues while the app is open instead of crashing.
- New offline crash report: if the app ever closes unexpectedly, the lock screen shows "Copy details" (technical info only, no diary text). Nothing is sent anywhere.

## 0.3.0-m3 — 7 Dec 2026 (Milestone 3: speech-to-text)
- On-device speech-to-text with whisper.cpp v1.7.4 (JNI, arm64; ARMv8.2 fp16 build picked automatically when the CPU supports it).
- Bundled model: Whisper base multilingual (q5_1, ~57 MB) inside the APK. Works offline right after install.
- Voice notes are transcribed automatically after saving (setting). Runs in the background with a generic "Processing" notification. If you lock mid-job, it finishes first and then the diary closes.
- Audio is decoded in memory from the encrypted file (no plaintext on disk) and processed in ~5-minute chunks split at quiet moments.
- Transcript under each voice note: tap a sentence to play from there, current sentence highlighted. Edit the text; the machine version is kept separately.
- When you correct words, the app offers "Always fix X → Y?" (auto-correct dictionary). Whole-word, works with Tamil.
- Re-transcribe per clip in Auto / English / Tamil; asks before replacing your edits.
- Speech & models screen: default language, auto-transcribe on/off, import models (.bin), model per language, benchmark, hint words, auto-correct list, re-transcribe all, stop queue.
- Timeline titles and previews use the transcript for voice-only entries.
- New GitHub Action "Convert Tamil model": converts a Hugging Face Tamil Whisper fine-tune (default vasista22/whisper-tamil-small) into an importable file. No PC needed.
- Database migration 2 → 3 keeps everything.

## 0.2.0-m2 — 7 Dec 2026 (Milestone 2: voice)
- Record screen: big mic, timer, live level bars, pause/resume, discard (with confirm), save. 30-minute limit per clip.
- Keeps recording with the screen off (foreground service, generic "Recording" notification).
- Crash-safe: AAC in ADTS frames, so a crash keeps everything recorded so far; on next unlock you're asked "Keep or discard?".
- Voice notes encrypted with Tink StreamingAead (AES-256-GCM); keyset stored inside the encrypted database.
- Playback with seek bar straight from the encrypted file (no decrypted copy on disk).
- Several voice notes per entry; "Add voice note" in the editor; delete a single clip.
- Timeline shows 🎙 total voice length; voice-only entries are titled "Voice note".
- Quick capture: home-screen widget, long-press app shortcut "Record", Quick Settings tile. Each one opens the unlock prompt, then starts recording.
- Database migration 1 → 2 keeps all M1 entries.

## 0.1.0-m1 — 7 Dec 2026 (Milestone 1)
- Project skeleton (Kotlin, Compose, Material 3, Room on SQLCipher).
- Privacy rules: no network permission (enforced in CI), no Google backup, FLAG_SECURE, private keyboard flag.
- Lock screen with fingerprint / screen-lock PIN; Keystore-wrapped database key; auto-lock (immediately / 1 min / 5 min).
- Typed entries with title, mood (5 emoji), favourite; edit and delete with confirmation.
- Timeline grouped by month.
- Privacy & settings screen that reads the app's real permissions at runtime.
- GitHub Actions: unit tests, signed release APK, permission check, APK artifact.
