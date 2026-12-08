# ParkedPlay

Personal, sideloaded Android app that shows video on the Android Auto screen **only while the car is parked**:
YouTube and other web pages, direct video URLs (MP4/HLS/DASH), local files, and (experimental) phone-screen mirroring.

> Not for the Play Store. Read [KNOWN_LIMITATIONS.md](KNOWN_LIMITATIONS.md) before using it in the car.
> The design and the research behind it are in [PLAN.md](PLAN.md).

## How it works

| | Path A: Car App Library (main path) | Path D: Android 17 parked video (future path) |
|---|---|---|
| What runs on the car | `ParkedPlayCarAppService`: a navigation-template app that draws video onto the car surface | `MainActivity`, projected by Android Auto as a parked "video" app |
| Motion signal | Car speed from `CarHardwareManager` | Android Auto hiding the app while driving **and** phone GPS speed |
| Your setup (S25 Ultra + 2025 RAV4) | ✅ The route for your car, but it needs the manual install step in [Real car](#5-real-car-path-a) | ❌ Toyota isn't on Google's parked-video list yet |

**Safety gate** (`core/gate/ParkedGate.kt`, unit-tested):
- No speed data, or data older than 3 s → **no video**.
- Speed above ~1 km/h → video hidden and playback paused **immediately**. The car screen says "Video paused while driving".
- Video unlocks only after the car has been at 0 for **2 s** straight.
- Audio continues while driving only if you turn on *Settings → Keep audio playing while driving*. It never continues when data is missing.
- Debug builds only: you can simulate parked or driving. The setting resets every time the car connects, and real motion always beats "simulate parked".

## 1. Requirements

- A Windows/macOS/Linux PC with the Android SDK (Android Studio), JDK 17 or newer, and `adb` on your PATH.
- The phone: Galaxy S25 Ultra, Android Auto app up to date.
- For DHU testing: the **Android Auto Desktop Head Unit** (Android Studio → SDK Manager → SDK Tools → "Android Auto Desktop Head Unit Emulator").

No API keys or secrets are needed.

## 2. Build

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk   (has the debug simulator)
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk (simulator compiled out; signed with the debug key)
./gradlew testDebugUnitTest    # safety-gate, source and DRM-detector unit tests
```

On Windows use `gradlew.bat`. If Gradle can't find the SDK, create `local.properties` containing `sdk.dir=<path to your Android SDK>`.

**Use the debug APK for the DHU and the release APK for the real car.** The release build has no parked/driving simulator, so nothing can override the speed gate in the car.

## 3. Phone setup

1. **Android developer options + USB debugging** (Samsung): *Settings → About phone → Software information*, then tap **Build number** 7 times. Go to *Settings → Developer options* and turn on **USB debugging**.
2. **Install**: plug in the phone and run `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
3. **Android Auto developer mode**: open *Settings → Connected devices → Android Auto* and scroll to the bottom. Tap **Version** (shown as "Version and permission info" on some builds) **10 times** and confirm.
4. **Unknown sources**: in Android Auto settings, open the **⋮** menu → **Developer settings** → check **Unknown sources**.
   - ⚠️ Google's docs say this setting applies to media, messaging and parked apps, **but not to Car App Library apps** like Path A. In a real car Path A also needs [step 5](#5-real-car-path-a). It may also be needed for the DHU; see 4.4.
5. Open ParkedPlay on the phone once. Add a source (paste a URL or pick a file) so the car-side list has something in it.

## 4. Test with the Desktop Head Unit (do this before the car)

### 4.1 Start the DHU
1. Phone: *Android Auto → ⋮ → Developer settings*, then **⋮ → Start head unit server**.
2. PC (phone connected over USB, screen unlocked):
   ```sh
   adb forward tcp:5277 tcp:5277
   cd "%LOCALAPPDATA%\Android\Sdk\extras\google\auto"     # macOS/Linux: $ANDROID_HOME/extras/google/auto
   desktop-head-unit.exe                                    # macOS/Linux: ./desktop-head-unit
   ```
   (USB accessory mode works too: `desktop-head-unit --usb`.)
3. In the DHU's app launcher, open **ParkedPlay**. When asked, allow the **car speed** permission on the phone.

### 4.2 Check the safety gate (debug APK)
The DHU usually doesn't report real speed, so the gate starts at **"Video off: no speed data"**. That's the fail-safe working.

| Step | Do | Expect |
|---|---|---|
| 1 | Open ParkedPlay in the DHU | "Pick a source", or "Video off: no speed data" once a source is picked |
| 2 | Tap the **bug** button on the car (or phone *Settings → Debug: Simulate parked*) | Toast "simulate PARKED". Yellow **SIMULATED PARKED (debug)** banner. Video can play |
| 3 | Tap **list** → pick a source → tap **▶** | Video plays on the DHU screen |
| 4 | Tap **bug** again ("simulate DRIVING") | Video vanishes **immediately**, playback pauses, "Video paused while driving" shows on screen and in the card |
| 5 | Phone: *Settings → Keep audio playing while driving* ON, then repeat step 4 | Video hidden, **audio continues**, screen says "Audio continues" |
| 6 | Tap **bug** again (real data) | Back to "no speed data": video and audio both off |
| 7 | Disconnect the DHU, then reconnect | Simulator is reset to "real data" |

The phone's status card shows the live signal: mode, last speed, age of the last update and updates per minute. Logs: `adb logcat -s ParkedGate CarSurface Mirror`.

DHU console commands `restrict all` / `restrict none` simulate Android Auto's driving UX restrictions. They change how the car UI behaves (e.g. shorter lists) but **don't feed the speed gate**; use the debug toggle for that.

### 4.3 Sources to try
- Direct URL: `https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4`
- YouTube link (opens the mobile site in a WebView; tap the car screen to press the site's play button)
- A local video file (phone: *Local file*)
- Mirror (phone: *Mirror phone screen*, accept the capture prompt), then pick "Phone screen (mirror)" in the car list. Open Netflix on the phone to see the DRM message.

On the car: **▶/❚❚** play/pause · **list** sources · **←** stop (and exit if nothing is loaded) · **bug** simulator (debug only) · the **pan** button enables scrolling for web pages.

### 4.4 If ParkedPlay doesn't appear in the DHU
Android Auto may refuse to show a sideloaded Car App Library app even in the DHU (Unknown sources doesn't cover it). The fix is the same install step as for the real car, below.

## 5. Real car (Path A)

> ⚠️ **What this step does:** Android Auto only runs Car App Library apps that it believes were installed from Google Play. Play review exists to keep unreviewed, distracting apps off car screens. The command below tells Android the Play Store installed ParkedPlay, which **gets around that check**. You chose to do this for your own phone (decision D2 in PLAN.md). It's a manual step that ParkedPlay never performs itself, it may stop working with any Android Auto or Android update, and ParkedPlay's own speed gate is then the only thing keeping video off while driving.

```sh
./gradlew assembleRelease
adb uninstall com.parkedplay                     # the installer can't be changed on an existing install
adb install -i com.android.vending app/build/outputs/apk/release/app-release.apk
adb shell dumpsys package com.parkedplay | grep -i installer    # check: installerPackageName=com.android.vending
```

If the installer line doesn't show `com.android.vending`, your Android build ignored `-i` and Android Auto won't list the app. In that case Path A can't run in the car (see KNOWN_LIMITATIONS.md).

**First drive checklist (parked, engine on):**
1. Connect to the RAV4 and open ParkedPlay on the car screen. Grant the speed permission on the phone if asked.
2. Open ParkedPlay on the phone and look at the status card: `speed 0.0 km/h`, `last update` **under 1000 ms**, and updates per minute above 0.
   - If "last update" keeps growing while parked, the car only sends speed when it changes. The gate will then show "speed data stopped" (fail safe). See KNOWN_LIMITATIONS.md → *Speed update rate*.
3. Play something. Then, with a passenger watching the screen and foot on the brake, release the brake slightly: video must disappear the moment the car creeps.

## 6. Path D (Android 17 parked video), for later

Only relevant once your S25 Ultra runs Android 17, Android Auto's parked video support reaches you, and Toyota/your RAV4 is supported.
1. Grant **Location** in ParkedPlay *Settings → Permissions* (used as the speed signal for Path D).
2. Keep Android Auto's **Unknown sources** on (it covers parked apps, so the normal `adb install` is enough).
3. If Android Auto offers ParkedPlay as a video app, it opens the big-button car layout. Video plays only while that layout is shown **and** GPS speed is about 0.

## Project layout

```
app/src/main/java/com/parkedplay/
  core/gate/      ParkedGate (pure logic), PlaybackPolicy, GateRepository, GateTicker
  core/player/    PlayerController (Media3), PlaybackGuard (enforces the policy)
  core/sources/   Source model + URL classification
  core/mirror/    MediaProjection mirroring, black-frame DRM detection
  core/web/       WebView setup and JS play/pause
  core/settings/  DataStore settings + recents
  car/            Path A: CarAppService, VideoScreen, SourcePickerScreen, SpeedMonitor, surface renderer
  parked/         Path D: car-display layout, phone GPS speed
  ui/             Phone Compose UI
app/src/test/     Unit tests (gate, policy, sources, DRM detector)
```
