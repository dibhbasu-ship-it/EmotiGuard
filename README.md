# EmotiGuard — real-time facial change detector with rule-based alerts

An Android app (Kotlin) that watches the front camera, measures facial changes with an on-device ML model
(MediaPipe Face Landmarker: 478 3D landmarks + 52 blendshapes + head pose), and runs **rules** that
trigger a **loud alarm**, an **SMS**, a **push notification to another phone (ntfy)**, or a **Telegram message**.

## Build & run
1. Open the `EmotiGuard` folder in Android Studio (Koala or newer, JDK 17).
2. Let Gradle sync. The first build downloads `face_landmarker.task` (~3.6 MB) into `app/src/main/assets/`.
3. Plug in a phone (Android 8.0+, USB debugging on) and press Run. Or from the command line: `./gradlew installDebug`.
4. Grant camera access, look at the screen with a neutral face, and tap **Calibrate** (2.5 s).

## What it detects (per frame, ~15–30 FPS)
| Feature | Source (blendshapes / pose) | Range |
|---|---|---|
| MOUTH_OPEN | jawOpen | 0–1 |
| SMILE / FROWN | mouthSmile L/R, mouthFrown L/R | 0–1 |
| LIP_PUCKER / LIP_PRESS | mouthPucker, mouthPress L/R | 0–1 |
| BROW_RAISE / BROW_FURROW | browInnerUp, browOuterUp L/R / browDown L/R | 0–1 |
| EYES_WIDE / EYES_CLOSED | eyeWide L/R / eyeBlink L/R | 0–1 |
| HEAD_TURN / HEAD_NOD / HEAD_TILT | yaw / pitch / roll vs. calibrated pose | degrees |
| HEAD_MOVEMENT | angular speed of head | deg/s |
| DISTRESS | weighted AU1+AU4+AU15+AU20+AU7 (inner brow up, brow lowerer, lip corner down, lip stretch, lid tightener) | ~0–1 |
| NO_FACE | time since a face was last seen | seconds |

Calibration subtracts your resting values, so 0 = neutral and thresholds transfer across people.
Values are EMA-smoothed to suppress jitter. The live panel shows each feature, with a yellow tick at the lowest active threshold. The bar turns red when the value is over it.

> DISTRESS is a heuristic built from facial action cues. It is **not** a validated clinical or emotion measure. Tune it on your own data before relying on it.

## Rules
Edit them in **Settings → Rules (JSON)**:
```json
{
  "id": "drowsy",
  "name": "Eyes closed > 2s (drowsy)",
  "feature": "EYES_CLOSED",
  "op": "GT",              // GT or LT
  "threshold": 0.6,
  "holdMs": 2000,          // condition must hold this long
  "cooldownMs": 15000,     // min gap between alerts for this rule
  "actions": ["ALARM", "SMS", "NTFY", "TELEGRAM"],
  "enabled": true
}
```
Defaults: sustained distress, drowsiness, mouth wide open, eyebrows raised, rapid head movement and face absent for 10 s. Shock (eyes wide) and looking-away rules are included but turned off.

## Alert channels
- **ALARM**: plays the phone's alarm tone on the alarm audio stream and vibrates, for N seconds. Stop it with **Stop alarm**.
- **NTFY** (easiest way to reach another phone, free, no account): install the **ntfy** app on the receiving phone, subscribe to a topic (use a long, random name), and put the same topic in Settings. You can point it at a self-hosted ntfy server too.
- **TELEGRAM**: create a bot with @BotFather to get a token. Send it a message, then open `https://api.telegram.org/bot<TOKEN>/getUpdates` to find your `chat.id`.
- **SMS**: sends a plain SMS through the phone's SIM (carrier charges apply). Needs the SEND_SMS permission. Google Play restricts this permission, so keep SMS for sideloaded or private builds.

Use **Send test alert** in Settings to check every configured channel.

## Architecture
```
CameraX (front, RGBA) ─► FaceLandmarkerHelper (MediaPipe, GPU→CPU fallback, LIVE_STREAM)
        └► FeatureExtractor (blendshapes + pose → calibrated, smoothed features)
              └► RuleEngine (hold time + cooldown per rule)
                    └► AlertDispatcher (alarm/vibrate · SMS · ntfy · Telegram)
OverlayView draws landmarks and feature bars · SettingsActivity stores config and rules in SharedPreferences
```

## Limitations and next steps
- Monitoring runs while the app is in the foreground (the screen is kept on). Unattended background use would need a foreground service with `foregroundServiceType="camera"`.
- To use a custom emotion classifier, feed the 52 blendshapes (or a face crop) to a TFLite model inside `FeatureExtractor` and expose its output as a new `Feature`.
- To log features to CSV for threshold tuning, hook into `MainActivity.onFaceResult`.
