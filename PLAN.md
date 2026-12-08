# ParkedPlay — Plan (awaiting approval)

Personal, sideloaded Android app (Kotlin) that plays video on the Android Auto head unit **only while parked**.
Status: **plan only — no code until you approve.** Research date: 2026-12-07.

---

## 1. Research: where Android Auto stands today

| Topic | Finding | Confidence |
|---|---|---|
| Car App Library | Stable **1.7.0**, RC **1.8.0-rc01**, alpha **1.9.0-alpha03** (Oct 2026). Nothing in 1.8/1.9 adds a video template. The only templates that hand you a raw `Surface` are the navigation ones (`NavigationTemplate`/`MapWithContentTemplate` + `SurfaceCallback`). | High (release notes) |
| Speed data | `CarHardwareManager` → `CarInfo.addSpeedListener` gives `Speed` (raw + display m/s). Needs `com.google.android.gms.permission.CAR_SPEED`. Android Auto does **not** expose gear, parking brake or a "driving state" to Car App Library apps, so speed is the only signal we get. | High |
| Official parked video on Android Auto | Announced at I/O (May 2026). YouTube began rolling out early Dec 2026. Requirements: **phone on Android 17+**, a recent Android Auto build (reports say 18.3 beta works and 18.1 doesn't), and a supported car. For developers: a normal Activity-based app with `android:appCategory="video"`. Google's docs still describe the Android Auto video category as **beta / early access by nomination**. | Medium: official docs lag the news, so some details come from secondary reports |
| Unknown sources (AA developer mode) | Lets AA run apps not installed from Play. Google's docs say it covers **media, messaging and parked apps** but **not Car App Library apps**. | High (developer.android.com/training/cars/testing) |
| Car App Library apps in a real car | AA only runs them if it thinks Play installed them. Third-party tools such as UnknownAuto, or `adb install -i com.android.vending`, fake the installer. **That gets around a Google trust check.** I won't build it in or do it quietly. See decision D2. | High |
| DHU | DHU is installed at `%LOCALAPPDATA%\Android\Sdk\extras\google\auto` (v2.1). The `restrict all` / `restrict none` console commands simulate driving. Launch: phone AA dev settings → "Start head unit server" → `adb forward tcp:5277 tcp:5277` → `desktop-head-unit.exe`. | High |
| Toolchain on this PC | JDK 21, SDK platforms 34 to 37.1, build-tools 37.0.0, git. Ready to build. | Verified |

## 2. Options compared

| | a. Car App Library + surface (Nav template) | b. MediaProjection mirroring | c. Media3 + WebView renderer | d. Official parked-video app (Android 17) |
|---|---|---|---|---|
| What it is | A `CarAppService` claims the nav category. ExoPlayer draws straight onto the car `Surface`. WebView draws via `VirtualDisplay` + `Presentation`. | Mirrors the whole phone screen into a `VirtualDisplay` on the car surface. | Not a car path by itself. It's the renderer that (a) or (d) uses. | A normal Activity with `appCategory="video"`. AA projects it while parked and hides it when driving. |
| Speed gate (`CarHardwareManager`) | ✅ Full control | ✅ (needs the (a) host to get a surface) | n/a | ❌ No `CarHardwareManager`. Relies on the system hiding the app, plus lifecycle. Whether Android 17 gives projected apps a restrictions API is still unconfirmed. |
| Works in DHU today | ✅ Most likely (to verify in M1) | ✅ via (a) | n/a | ⚠️ Needs Android 17 phone + AA beta + early access |
| Works in a real car, sideloaded | ❌ Not without faking the installer (D2) | ❌ Same as (a) | n/a | ✅ Unknown sources covers parked apps, if your phone, AA version and car qualify |
| Touch on car screen | Limited: `SurfaceCallback` gives taps/scroll. Plus an ActionStrip for buttons. | Poor: forwarding taps to the phone UI isn't possible without accessibility hacks | WebView taps forwarded via the Presentation | ✅ Full touch, native UI |
| DRM (Netflix, etc.) | Not applicable (our own player) | ❌ Black frames: `FLAG_SECURE` content is blanked from projections | ❌ Widevine L1 output isn't allowed onto a VirtualDisplay | ❌ Only the real Netflix app, when Google allows it |
| Survives AA updates | Fragile: nav-category misuse and sideload checks | Fragile, and Android 15+ screen-share protections | n/a | ✅ The path Google supports |
| Effort | Medium-high | Medium (on top of a) | Medium | Low-medium |

### Recommendation

**One APK, a shared core, and two car entry points, built in this order:**

1. **Shared core:** `ParkedGate` (pure Kotlin, unit-tested), Media3/ExoPlayer, the WebView renderer (option c), the source picker, settings, and the phone UI.
2. **Car path A (Car App Library surface, option a) comes first.** It's the only path that meets your hard requirement of a `CarHardwareManager` speed gate, and you can fully test it in the DHU now on any Android version. Mirror mode (option b) is a source inside this path, not a separate app.
3. **Car path D (official parked video, option d) comes second.** It uses the same player and the same `ParkedGate` (fed by lifecycle and system restrictions, failing safe). It's the path that runs legitimately in your real car once your phone is on Android 17 and AA's video support reaches you.

Why not D alone: it can't satisfy the speed-gate requirement as written, and it depends on early access I can't verify from here. Why not A alone: in your real car it only works if you fake the installer, which Google's trust check exists to prevent.

## 3. Decisions (answered 2026-12-07)

- **D1:** Samsung Galaxy S25 Ultra. Android version still to be checked (Settings → About phone → Software information). Path D needs Android 17.
- **D2:** Option (ii): real-car use. The README documents the manual `adb install -i com.android.vending` step and its risks. Nothing is automated.
- **D3:** 2025 Toyota RAV4 XLE. Toyota is **not** on any reported parked-video brand list, so Path D is unlikely to appear in this car for now. Path A plus D2 is the real-car route.
- **D4:** Keep mirroring as an experimental source.
- **Addendum, Path D speed signal:** Path D has no `CarHardwareManager`. To keep the rule "no speed data → no video", Path D also needs **phone GPS speed ≈ 0** (fresh fix) on top of the app being shown on the car display. Without location permission or a GPS fix, Path D video stays blocked.

### Original questions

- **D1. Phone:** Which model and Android version? Is it Android 17 yet? This decides whether Path D can run for you today.
- **D2. Faking the installer for Path A in the real car:** Pick one: (i) don't support it, so Path A is DHU-only and Path D is for the car; or (ii) document the `adb install -i com.android.vending` step in README as your own manual choice, with the warning that it bypasses AA's install-source check and may break with any AA update. **My default is (i).** I won't automate either.
- **D3. Car:** Make, model and year? This tells us whether it's on the parked-video list (for Path D).
- **D4. Mirror mode:** Keep it? It's the most fragile part and can't show DRM apps (black frames). I recommend keeping it as an experimental source in Path A only.

## 4. Safety gate design (`ParkedGate`)

This is pure Kotlin with no Android dependencies, so it's fully unit-testable. Its inputs:

- `SpeedSample(metersPerSecond, timestampMs)` from `CarInfo` (Path A), or `SystemRestriction(active)` from lifecycle/restrictions (Path D)
- `nowMs`, `DebugOverride { NONE, SIMULATE_PARKED, SIMULATE_DRIVING }`, `allowAudioWhileDriving`

Its output is `GateState`: `Parked` (video allowed), or `Blocked(reason ∈ {DRIVING, NO_SPEED_DATA, STALE_SPEED_DATA, SYSTEM_RESTRICTED, SIMULATED_DRIVING})`, plus `audioAllowed`.

Rules:
1. **Fail safe:** no sample yet, sample older than 3 s, or a speed reading the API marks unavailable → `Blocked`. No video.
2. **Moving:** speed > 0.3 m/s (about 1 km/h, to absorb sensor jitter) → `Blocked(DRIVING)` **immediately** (no debounce going this direction).
3. **Parked:** speed ≈ 0 must hold **continuously for 2 s** before video is allowed. This prevents flapping in stop-and-go traffic.
4. **Debug override (debug builds only):** `SIMULATE_DRIVING` always blocks. `SIMULATE_PARKED` lets you test in the DHU without speed data, **but a real speed reading above the threshold always wins**. The override resets each time a car session starts, and while it's active the car screen shows a "SIMULATED PARKED" banner.
5. **On Blocked:** pause the player, detach the video surface, and draw the "Video paused while driving" screen. Audio continues **only if** `allowAudioWhileDriving` is on and the reason is `DRIVING` or `SYSTEM_RESTRICTED`. It never continues for a missing-data reason.
6. Every transition is logged (tag `ParkedGate`) for debugging in the DHU.

Unit tests (JUnit, `./gradlew test`) cover: no data, stale data, the moving→blocked latency, the 2 s parked debounce, jitter around the threshold, the override never beating real motion, the audio setting per reason, and the system-restricted path.

## 5. Architecture

```
app/
  core/gate/        ParkedGate, GateState, SpeedSample (pure Kotlin + tests)
  core/player/      PlayerController (Media3 ExoPlayer, one instance, shared)
  core/web/         WebRenderer (WebView in a Presentation on a VirtualDisplay)
  core/mirror/      MirrorSource (MediaProjection → VirtualDisplay), DRM/black-frame detector
  core/sources/     Source model: Url (direct media vs web page), LocalFile (SAF picker), Mirror
  core/settings/    DataStore: allowAudioWhileDriving, debug override, last source
  phone/            Compose UI: source picker, controls (play/pause, seek, volume), settings
  car/              Path A: CarAppService, Session, VideoScreen (NavigationTemplate + ActionStrip:
                    play/pause, back, source), SurfaceRenderer, SpeedMonitor → ParkedGate,
                    PausedWhileDrivingScreen
  parked/           Path D: VideoParkedActivity (appCategory="video"), large-target controls
```

- **Direct URLs** (`.mp4`/`.m3u8`/`.mpd`) and local files go to ExoPlayer. **Web pages and YouTube** go to WebView (`m.youtube.com`). No API key and no secrets: there's no YouTube Data API.
- **DRM detection:** in mirror mode, sample frames from the VirtualDisplay. If they're consistently pure black while the phone shows a known DRM app (Netflix, Disney+ or Prime in the foreground, checked via the `UsageStats` permission, which is opt-in), show: "This app blocks screen capture (DRM). It can't be shown on the car screen." **No bypass.** ExoPlayer never loads DRM streams: we don't configure `DrmSessionManager`, so DRM content fails with a clear error message.
- minSdk 29, targetSdk 36 (I'll move to 37 if AGP supports it cleanly), Kotlin + Compose, AGP and Kotlin at the latest stable versions.

## 6. Milestones (small commits)

- **M0:** Gradle skeleton, `assembleDebug` green, `.gitignore`.
- **M1:** `ParkedGate` + unit tests (written test-first).
- **M2:** Player core + phone UI (sources, controls, settings, debug toggle).
- **M3:** Path A: CarAppService, surface rendering of ExoPlayer, speed monitor, paused-while-driving screen. Verify in DHU (`restrict all` + debug toggle).
- **M4:** WebView renderer on the car surface (YouTube/web).
- **M5:** Mirror source + DRM detection message (if D4 = keep).
- **M6:** Path D: parked video activity (if D1 says Android 17, otherwise built but untested).
- **M7:** README.md (developer mode, Unknown sources, build, sideload, DHU), KNOWN_LIMITATIONS.md.

## 7. Restrictions I already know I'll hit (explained, not worked around)

- AA ignores Unknown sources for Car App Library apps, so Path A only works in the real car via D2.
- A navigation-category app that shows video goes against Play policy. That's fine for a sideloaded personal build, but it's another reason AA could start blocking it after an update.
- AA gives Car App Library apps speed only, not gear or parking brake. "Parked" therefore means sustained speed of 0, which is weaker than the parking-brake check the official YouTube integration uses.
- Car surface touch is limited to taps and scrolls, so web pages are hard to navigate on the car screen. Pick the content on the phone and control it from the car.
- `FLAG_SECURE`/Widevine content shows as black frames in projection. This is detected and reported, never bypassed.
