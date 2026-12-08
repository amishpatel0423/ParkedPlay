# Known limitations

## DRM apps (Netflix, Disney+, Prime Video, Max, …)
- These apps mark their video windows secure (`FLAG_SECURE`) and use Widevine. A secure window shows up **black** in any screen capture, including ParkedPlay's mirror mode.
- ParkedPlay **detects** this: the mirrored picture stays solid black for about 3 s. It then shows *"<App> blocks screen capture (DRM). It can't be shown on the car screen."* It names the app if you grant Usage access; otherwise it gives a generic message. A long, very dark movie scene can trigger the generic message by mistake.
- ParkedPlay never tries to bypass DRM. Its own player has no DRM support either: DRM-protected streams fail with a clear "DRM-protected" message.
- The only legitimate route for these apps is Google's parked-video program (Path D) and the apps opting in.

## Car compatibility (2025 Toyota RAV4 XLE + Galaxy S25 Ultra)
- **Path D (official parked video)** needs Android 17 on the phone, a supporting Android Auto version, and a supported car brand. Reports from Dec 2026 list BMW, Ford, Genesis, Hyundai, Kia, Mahindra, Mercedes-Benz, Renault, Škoda, Tata and Volvo, **not Toyota**. Expect Path D not to appear in the RAV4 for now.
- **Path A** only runs in the car through the manual "installer" step in the README (Car App Library apps ignore Unknown sources).
- **Speed is the only motion signal.** Android Auto gives Car App Library apps vehicle speed, but not gear, parking brake or a "driving" flag. "Parked" therefore means *speed has been 0 for 2 s*, a weaker check than official YouTube's parking-brake requirement. Stopped in traffic counts as "parked" after 2 s. Don't use it at red lights.
- **Speed update rate (unverified in a real car).** The gate treats speed data older than 3 s as missing. If the RAV4/Android Auto only sends speed when it *changes*, the gate will report "speed data stopped" while parked and keep video off. That's safe, but it makes the app unusable. Check *last update* in the phone status card. If this happens, the fix is a deliberate change to `ParkedGate.CAR_SPEED_CONFIG.staleAfterMs`, and it weakens the fail-safe.
- **Touch on the car screen.** Taps on the video area reach ParkedPlay only on hosts with Car API level 5+ (`SurfaceCallback.onClick`). Scrolling web pages needs the pan button. On older hosts, use the action-strip buttons and control web pages from the phone.
- **Picture size.** Video is drawn at the car surface's resolution (often 800×480 or 1280×720 over wireless Android Auto) and letterboxed.

## Android Auto updates can break this app at any time
- **Install-source check:** Android Auto refuses Car App Library apps not installed by Play. The `adb install -i com.android.vending` step may stop working on a future Android or Android Auto release, or Google's late-2026 developer-verification changes may block it. Then Path A won't show up in the car. There's no supported fix.
- **Template misuse:** Path A declares the *navigation* category only to get the drawing surface that navigation templates provide. It isn't a navigation app. Android Auto could start enforcing navigation behaviour, hiding such apps, or showing them in the wrong place.
- **Host validation:** debug builds accept any host. Release builds accept only the hosts in the Car App Library's sample allowlist (Android Auto and the DHU). A new Android Auto signing key would need a library update.
- **Path D assumptions (not testable here):** the app assumes Android Auto projects the launcher activity for `appCategory="video"` apps and hides it while driving. If Android Auto behaves differently, the phone GPS check still keeps video off while moving, but the layout may not appear at all. Android Auto may also list ParkedPlay twice (navigation and video).
- **Library versions:** built on Car App Library 1.7.0 (stable). 1.8.0-rc01 and 1.9.0-alpha03 exist but add no video features.

## Debug builds in the car
The debug APK's **"simulate parked"** override lets video play when there is **no** speed data. Real motion always wins, and the override resets every time the car connects. But if the speed signal fails while you're driving with the override on, the override would allow video. **Use the release APK in the car**, which has the simulator compiled out.

## Mirror mode (experimental)
- Android asks for screen-capture consent every time you start mirroring (Android 14+), and Android 15+ may hide notifications or sensitive content in the capture.
- The phone's portrait screen appears letterboxed on the landscape car screen.
- **Audio from the mirrored app is not controlled by ParkedPlay.** When the car moves, the mirrored picture is cut, but sound from the app on the phone (e.g. a browser playing a video) keeps playing unless you pause it on the phone.
- If the phone locks, the car shows the lock screen (or black).

## Web / YouTube
- YouTube runs as the mobile website inside a WebView. There's no YouTube API and no key, so expect ads, cookie/sign-in prompts, and some videos refusing playback in a WebView. Picture-in-picture, background play and Premium features don't apply.
- ParkedPlay's play/pause for web pages acts on the first `<video>` element on the page. Seek and volume use the site's own controls.
- While video is blocked and audio isn't allowed, the page is suspended and re-paused every second so autoplay can't restart sound.

## Not verified by the build itself
The project builds (`assembleDebug`, `assembleRelease`), its unit tests and lint pass, and the phone UI and ExoPlayer playback were checked on an Android 17 emulator. The **car side (Path A in the DHU or a real car, and Path D) hasn't been run yet**: the development emulator only has the Android Auto stub. Follow README §4 for the first DHU run.
