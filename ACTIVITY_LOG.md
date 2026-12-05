# Facedynamics — Activity Log

Chronological record of changes. Newest entries are appended at the bottom.
Dates use the project owner's timezone (Asia/Kolkata).

## 2026-12-03
- Created the Android app (Kotlin): CameraX + MediaPipe Face Landmarker
  (blendshapes + head pose) → calibrated feature extractor → rule engine →
  alerts (alarm/vibration, SMS, ntfy, Telegram). Initial name: EmotiGuard.
- Set up GitHub repo `dibhbasu-ship-it/EmotiGuard` and a GitHub Actions
  workflow that builds a debug APK and publishes it as the `latest` release.
- Hid the face mesh overlay, then removed it entirely.

## 2026-12-04
- Removed the heuristic "distress" score (and its default rule).
- Removed SMS entirely (SEND_SMS permission + code) to be Google Play-safe.
- Added first-run consent + "entertainment only, not a safety/medical device"
  disclaimer, plus an in-app "How to create an alert" help dialog.
- Added PRIVACY.md and a GitHub Pages privacy page (docs/index.html); removed
  the source-repo link from the privacy page (email contact placeholder).
- Added a committed stable debug signing key so builds install over each other.
- Renamed the app to Facedynamics (user-facing name, consent, privacy text).
- Set applicationId to com.facedynamics.app (Play identity).

## 2026-12-05
- Added Google Play Billing + free/Pro gating: one-time `pro_unlock` product;
  Free = max 2 active rules + local alarm; Pro = unlimited rules + online alerts.
- Play-readiness: targetSdk/compileSdk 36, AGP 8.9.1, Gradle 8.11.1; adaptive
  vector app icon; release signingConfig from env + manual `release-aab`
  workflow that builds a signed App Bundle from repo secrets.
- Drafted Play Store listing copy (STORE_LISTING.md) and generated store
  graphics (play-assets/: 1024x500 feature graphic, 512x512 icon).
- Started this activity log; it is updated and committed with each change going
  forward.
- Generated the release/upload keystore (RSA 2048, alias `upload`) and delivered
  it to the owner out-of-band (file transfer, not committed). Keystore and
  passwords are intentionally NOT stored in the repo. Next: owner adds the four
  RELEASE_* GitHub secrets, then the `release-aab` workflow can produce a signed
  bundle.
- Owner added the RELEASE_* secrets; ran the `release-aab` workflow successfully.
  Produced the first Play-ready signed App Bundle (Facedynamics-release-aab,
  ~26 MB) as a workflow artifact.
- Pro hidden behind a master switch (`Entitlements.PRO_ENABLED = false`): no
  "Unlock Pro" button, no Pro text, no online-alert (ntfy/Telegram) settings,
  billing not started. Free tier now allows 1 active alert (local alarm only).
  Default rules: only "Mouth wide open" enabled, the rest are disabled examples.
  Store listing copy updated to drop Pro/online-alert mentions. Billing code is
  kept intact for later; flip `PRO_ENABLED` to true to bring Pro back.
- Privacy policy contact email set to the owner's address (docs/index.html and
  PRIVACY.md), replacing the placeholder.
