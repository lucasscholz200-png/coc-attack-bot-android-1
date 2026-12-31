# CoC Attack Bot — Android

An on-phone version of the attack-automation framework: no PC/ADB needed
at runtime. It uses Android's **Accessibility Service** API to simulate
taps (instead of `adb shell input tap`) and the **MediaProjection** API to
grab screenshots (instead of `adb exec-out screencap`) — the only way to
do this without root.

**Heads up:** this is a bigger step than the PC version, both technically
and in terms of risk. Accessibility-service automation is a well-known
signature that anti-cheat/anti-bot systems specifically watch for, and it
needs permissions (Accessibility Service, "cast screen") that are
conspicuous if anyone looks at your phone's settings. Use a throwaway
account. This app can only be installed by sideloading an APK you build
yourself — it's not something to submit to the Play Store (Google removes
apps that automate gameplay like this).

## Requirements

- **Android Studio** (Hedgehog or newer) — this is a real Gradle project,
  open the `CoCAttackBot/` folder directly in Android Studio and let it sync.
- A device or emulator running **Android 10+ (API 29)**.
- No PC needed to *run* the finished app, but you'll likely still want one
  once, to crop template images from screenshots (easier on a big screen).

## Project layout

| File | Responsibility |
|---|---|
| `Config.kt` | All tunables: strategy list, learning rate, troop tray / button coordinates |
| `GestureHelper.kt` | Dispatches taps/swipes through the Accessibility Service |
| `BotAccessibilityService.kt` | The Accessibility Service itself — mostly a thin shell that hands off to `GestureHelper` |
| `ScreenCaptureService.kt` | Foreground service holding the MediaProjection session; exposes the latest frame as a `Bitmap` |
| `TemplateMatcher.kt` | Pure-Kotlin template matching (see "Known limitations" below) |
| `Strategies.kt` | Turns `(strategy, sector)` into actual (x, y, troop) deployment points |
| `AttackAgent.kt` | The learning core — linear contextual bandit over `(strategy, sector)` arms, persisted to JSON |
| `AttackOrchestrator.kt` | Runs one full attack end-to-end and loops it |
| `MainActivity.kt` | The UI: permission flow buttons, start/stop, live stats |

## Setup & permission flow

1. Open the project in Android Studio, let Gradle sync, hit Run on your
   device/emulator.
2. In the app, tap **1. Enable Accessibility Service** — this opens
   Android's Accessibility settings; find **CoC Attack Bot** in the list,
   turn it on, and accept the warning dialog (Android always shows one for
   apps that request gesture/content access — that's expected).
3. Tap **2. Start Screen Capture** — Android will show a system dialog
   asking you to confirm screen recording; accept it. (On Android 14+ this
   permission is **not** remembered between service restarts — if you kill
   the app or it gets backgrounded and killed by the OS, you'll need to
   tap this again.)
4. Open Clash of Clans yourself and get to the main village screen.
5. Back in CoC Attack Bot (you can switch apps — the Accessibility Service
   and the capture service both keep running in the background), tap
   **3. Start Bot**. Switch back to Clash of Clans to watch it work, or
   leave it in the background.
6. **Stop Bot** stops cleanly after the attack in progress finishes.

## What you need to calibrate yourself (this won't work out of the box)

- **Template images**: crop PNGs of each building/defense type, and the
  filled-star icon from the end-of-battle screen, from your own
  screenshots. Drop them into:
  `/sdcard/Android/data/com.example.cocattackbot/files/templates/`
  (reachable from most file manager apps, or via `adb push` /
  `adb pull` if you do have a PC handy for this one step; no root needed
  since this is app-specific *external* storage, not internal).
- **Pixel coordinates** in `Config.kt` (`TROOP_TRAY_POSITIONS`,
  `ATTACK_BUTTON_POS`, etc.) and in `AttackOrchestrator.kt`
  (`STAR_POSITIONS` lives in `Config.kt` too) — for your device's actual
  resolution and the current game UI.
- `applicationId` in `app/build.gradle.kts` — change it if `com.example.*`
  collides with anything else on your device.

## Known limitations

- **`TemplateMatcher.kt` is a stop-gap.** It's pure Kotlin with no
  dependencies, which keeps the project simple to build, but it's slow
  (easily a second+ per template on a mid-range phone) and less accurate
  than a real computer-vision library. For anything serious, add the
  [OpenCV for Android SDK](https://opencv.org/android/) as a module
  (`:opencv`, referenced but commented out in `app/build.gradle.kts`) and
  reimplement `TemplateMatcher.matchAll()` using `Imgproc.matchTemplate` —
  the `Detection` return type is designed to stay the same either way, so
  nothing else needs to change.
- **Destruction % is a rough stand-in** (`stars / 3 * 100` in
  `AttackOrchestrator.runOneAttack`). Add a real reading — either OCR
  (e.g. Google ML Kit's on-device text recognition) or a template/bar
  read of the destruction meter — for an accurate reward signal.
- **Troops lost** is likewise estimated proportionally to stars, not
  actually measured; a real post-battle "troops used" read would give the
  efficiency term in the reward a much better signal.
- Sitting through the full ~3 minute attack timer (`delay(170_000)` in
  `AttackOrchestrator`) makes each training iteration slow; a real speedup
  would mean detecting "no more usable troops" and ending the battle early.
- A handful of Android APIs used here (`windowManager.defaultDisplay`,
  `getParcelableExtra`) are deprecated in favor of newer APIs but still
  function — Android Studio will flag them as warnings, not errors.

## Learning behavior

Identical model to the PC version: `AttackAgent` picks a `(strategy,
sector)` arm epsilon-greedily from a linear value estimate conditioned on
the scouted base's "fingerprint" (building density per compass sector),
then nudges that arm's weights toward the observed reward after each
battle. State persists to `agent_state.json` next to the templates folder,
so learning carries over between app restarts.
