# Changelog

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
