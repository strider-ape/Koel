<p align="center">
  <img src="assets/koel-banner.svg" alt="Koel — call recorder" width="520">
</p>

A personal call recorder for Android that records **both sides** of a call, silently,
**without root and without unlocking the bootloader**. Built for a Poco M4 Pro 4G
(codename `miel`, HyperOS 1.0 / Android 13) but should work on most Xiaomi/Poco devices.

## How it works

Android blocks ordinary apps from recording call audio (`VOICE_CALL` source). But the
**ADB shell user** (uid 2000, `com.android.shell`) is allowed to — that is how scrcpy
records call audio. [Shizuku](https://shizuku.rikka.app/) starts a small service as that
shell user, and Koel records through it.

```
MainActivity (UI)
  └─ ShizukuManager ── binds ──▶ RecorderService  (runs as uid 2000 via Shizuku)
                                   └─ AacRecorder  (AudioRecord VOICE_CALL → AAC/.m4a)
  └─ CallRecorderService (foreground, watches TelephonyCallback call state)
```

- `ShellContext` makes the recording process present itself as `com.android.shell` so the
  audio system accepts the capture (same trick as scrcpy's `FakeContext`).
- Recordings are saved to the app's external files dir as `.m4a`, named by time/direction/number,
  with a copy in Download/Koel (or a folder chosen in Settings) that stays if Koel is uninstalled.

## Feasibility — proven on 2026-10-12

Recorded a real call over scrcpy on the actual device. All three sources carried audio:
`voice-call` (both sides), `voice-call-downlink` (other party), `voice-call-uplink` (self).
See `research/calltest/` (wav files git-ignored). The two sides differ in level; a future
version can auto-balance them.

## Setup

See **[SETUP.md](SETUP.md)** for step-by-step on-device setup — installing Shizuku, the
two MIUI/HyperOS USB-debugging toggles, granting permission, and battery hardening.

## Build

Requirements: JDK 21, Android SDK (platform 37, build-tools 36), Gradle wrapper included.

```
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release builds are signed with Koel's release key: put `release.jks` and `keystore.properties`
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) in the project root. Both are
git-ignored. Without them, builds fall back to the debug key. Debug builds use the release key
too when it's present, so they install over the released app.

```
./gradlew :app:assembleRelease
```

## On-device setup

1. Install **Shizuku** from the Play Store and start it (via wireless debugging, or ADB).
2. Open Koel and follow its three setup steps: calls and contacts, Shizuku, then **Turn on**.

## Status

- [x] Feasibility proven (call audio capturable as shell user)
- [x] Core recorder (Shizuku service + AAC encoder)
- [x] Call-state watcher + foreground service
- [x] Minimal UI (status, auto-record toggle, recordings list)
- [x] First debug APK builds
- [x] Install + first real recording test on device (both sides captured)
- [x] Real-time audio enhancement (high-pass, low-pass, auto-level) — v0.2
- [x] Caller number/name from call log; correct in/out direction — v0.3
- [x] Auto-save recordings to Download/Koel — v0.4
- [x] Reboot reminder (Shizuku needs restart after reboot) — v0.5
- [x] Contact names in any script (Persian, Arabic, Gujarati, Hindi, …) — v0.6
- [x] Works on Android 14+ (the call watcher no longer claims the microphone) — v0.6
- [x] Auto-record survives Koel being killed; the recorder reconnects by itself — v0.6
- [x] "Get Shizuku" opens the Play Store when Shizuku isn't installed — v0.6
- [x] Signed with a release key (v0.5.0 must be uninstalled once) — v0.6
- [x] New look: wallpaper colours, dark mode, Material 3 Expressive, Koel's own icon — v0.7
- [x] Library with waveforms, search and filters; full-screen player with lock-screen controls — v0.7
- [x] First-run setup, one step per screen, with help for each Shizuku state — v0.7
- [x] Star calls; delete old calls by themselves (starred calls are kept) — v0.7
- [x] Choose the folder for copies; bring calls back from it after a reinstall — v0.7
- [x] Live call timer in the recording notification — v0.7
- [x] Incoming calls are named however long they rang (they were "Unknown" after ~10 s) — v0.7.1
- [x] Calls survive the recorder or Koel being stopped mid-call, and only show once saved — v0.7.2
- [x] Floating glass bottom bar that stretches under your finger — v0.7.3
- [x] Copies that fail are retried and reported; Home asks for Autostart on Xiaomi phones — v0.7.3
- [ ] HyperOS battery saver helper in the app (documented in SETUP.md; Home already asks for Autostart when it is off)
- [ ] Enhanced/raw toggle in the player
- [ ] Later: on-device transcription (Hindi/English), encryption
