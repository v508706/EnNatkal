# Changelog

## 0.1.0-m1 — 7 Dec 2026 (Milestone 1)
- Project skeleton (Kotlin, Compose, Material 3, Room on SQLCipher).
- Privacy rules: no network permission (enforced in CI), no Google backup, FLAG_SECURE, private keyboard flag.
- Lock screen with fingerprint / screen-lock PIN; Keystore-wrapped database key; auto-lock (immediately / 1 min / 5 min).
- Typed entries with title, mood (5 emoji), favourite; edit and delete with confirmation.
- Timeline grouped by month.
- Privacy & settings screen that reads the app's real permissions at runtime.
- GitHub Actions: unit tests, signed release APK, permission check, APK artifact.
