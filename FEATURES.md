# Feature status

Numbers follow PART C of the build prompt. Status: ✅ done · 🟡 partial · ⏳ planned

| # | Feature | Status | Notes |
|---|---|---|---|
| 0 | Privacy rules (no INTERNET, no backup, FLAG_SECURE, IME flag, CI check) | ✅ M1 | |
| 1 | Home screen: record + write | ✅ M2 | |
| 2 | Record screen | ✅ M2 | 30-min limit, pause/resume, level bars |
| 3 | Widget / shortcut / Quick Settings tile | ✅ M2 | Opens the unlock prompt, then auto-starts recording. Recording *before* unlocking isn't supported (the audio key is only available after unlock). |
| 4 | Entry model | 🟡 M2 | + audio clips. Photos and tags come later |
| 5 | Crash-safe recording | ✅ M2 | ADTS frames + recovery dialog |
| 6 | Auto-transcribe after save | ✅ M3 | Setting: on/off. "Only on charger" not done yet |
| 7 | Tap a sentence to seek | ✅ M3 | Current sentence highlighted while playing |
| 8 | Editable transcript, machine text kept | ✅ M3 | Engine + model + language stored per transcript |
| 9 | Model manager | ✅ M3 | Import, delete, per-language model, benchmark (first 30 s of latest clip) |
| 10 | Per-clip language | ✅ M3 | Re-transcribe menu: Auto / English / Tamil |
| 11 | Hint words | ✅ M3 | Sent as Whisper initial prompt |
| 12 | Auto-correct dictionary | ✅ M3 | "Always fix this?" after edits |
| 13 | Re-transcribe all | ✅ M3 | Keeps edited transcripts |
| 14 | Timeline | ✅ M1 | Calendar view comes in M4 |
| 15–17 | Tags, people, search, prompt templates | ⏳ M4 | |
| 18–20 | On this day, stats, reminders | ⏳ M5 | |
| 21 | First-run setup + lock | 🟡 M1 | Recovery key moves to M6 (it belongs with the backup passphrase) |
| 22 | Auto-lock | ✅ M1 | |
| 23 | Privacy proof screen | ✅ M1 | |
| 24 | Decoy diary | ⏳ stretch | |
| 25–28 | Encrypted backup / restore / export | ⏳ M6 | |
| 29 | Local AI | ⏳ optional | |
| 30 | Tamil UI strings | 🟡 M1 | App name localised; full strings in M7 |
| 31 | Accessibility | ⏳ M7 | |
| 32 | Tests | 🟡 M1 | Timeline logic unit tests |

## Deviations from the prompt (deliberate)
- **Transcription runs in an in-app queue + foreground service** rather than WorkManager: the encrypted DB is only open while unlocked, so the job must run while the session is alive. Locking mid-job defers closing the DB until the job ends.
- **arm64 only** (no 32-bit or x86 build) to keep the APK and build time small.
- **Bundled model is base q5_1 (~57 MB)** rather than full base (~142 MB).
- **Audio format: AAC (ADTS) at 16 kHz mono 48 kbps** rather than Opus: built into every Android phone, crash-safe, about 360 KB per minute. M3 decodes it to PCM for Whisper.
- **Playback via MediaPlayer + a decrypting MediaDataSource** instead of Media3/ExoPlayer: fewer dependencies, same result.
- **minSdk 30 (Android 11)** instead of 29: needed for a Keystore key that accepts fingerprint *or* PIN.
- **No Hilt yet**: a single small `Session` object is enough for M1; Hilt can come in later if the app grows.
- **Bundled Noto Sans Tamil font skipped**: Android already ships Tamil fonts.
- **Release key in GitHub secrets** (`ENNATKAL_KEYSTORE_BASE64`, `ENNATKAL_KEYSTORE_PASSWORD`), never in the repo.
