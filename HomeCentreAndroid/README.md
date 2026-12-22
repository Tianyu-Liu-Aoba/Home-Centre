# Home Centre for Android

Home Centre is a Kotlin and Jetpack Compose tablet dashboard. It works on Android 9 or newer without root or a bootloader unlock. This is a debug prototype. Its Material 3 Expressive theme uses a pinned pre-release library. The day and night landscape is drawn locally with Compose Canvas. Choose wallpaper colours in Settings on Android 12 or newer.

## First run

1. Install [the debug APK](app/build/outputs/apk/debug/app-debug.apk) on a test device. Open **Home Centre**. The tablet works offline for notes, timers, app brightness and media volume.
2. Tap **Household** to create a profile. Profiles are personalisation, and anyone at the tablet can switch between them. Use separate Android users where available for private app logins. Switching Home Centre profiles leaves the Android media session and kitchen timer shared.
3. Tap the music card, then **Playback access** if you want song details and transport controls. Android grants broad notification access. The app only queries active media sessions. Use **Open Music** to launch or install Apple Music. Playback controls depend on the current player. Sign-in, audio fidelity, spatial audio and library access belong to the player. FCast and Android screen casting open separate software. The app contains no AirPlay or Google Cast receiver.
4. Tap **Timer** to select a duration and to enable timer notifications and exact alarms. A notification is sent on expiry if allowed by Android. Without exact alarms the OS may delay it. The timer uses wall time. Manual clock changes can shift deadlines. Reboot and force-stop cancel scheduled alerts. The display restores its saved deadline on launch.
5. **Saved** accepts recipes, text and links, including Android's share menu. Saved items use private app storage. They are readable by anyone who selects that profile.
6. **Devices** accepts a Home Assistant HTTPS base URL and long-lived access token. Use a dedicated low-privilege Home Assistant user. The app reads states and calls services for lights, fans, switches and scenes. It refreshes on resume, on request and after a command. No test or simulated devices are inserted.
7. **Agent** accepts the full HTTPS URL of a chat completions endpoint, a model and optional bearer key. Each question is sent independently. Replies have no app permissions or tools. You can save a reply as a note. URLs must have a trusted TLS certificate. A private HTTPS service reachable via a VPN works without public port forwarding.

## Phone remote

On trusted private Wi-Fi, tap the QR button and start a 10-minute session. Scan the QR with a phone on the same LAN. On NFC-equipped tablets you may write the temporary URL to an empty writable NDEF tag. It expires with the session. Keep Home Centre visible. Stop sharing from the QR button, switch profiles, or leave the app.

The built-in HTTP server listens on the active Wi-Fi IPv4 address. It uses a random per-session code in the URL fragment. Requests require that code, a matching host and a same-origin browser request. **HTTP is unencrypted.** Anyone with the code or access to the network traffic could operate the remote. Use it only on a trusted LAN and never forward its port. The remote can send playback commands, submit text for review, and request toggling one light explicitly chosen on the tablet. It cannot read saved notes, service credentials, chat responses or the home device list. Sending a link never opens it automatically. Some routers isolate wireless clients, which blocks pairing.

## Extension points

- [Household.kt](app/src/main/java/dev/homecentre/Household.kt) defines ProfilePort and AccountPort. Local profiles use stable IDs. The account slot is scoped by profile and provider. Replacing a binding updates one provider. Account records are encrypted by AES-GCM with an Android Keystore key. Profile removal clears its records. Revoke tokens at the service separately. MUSIC reserves an account slot for a future authorised music provider. No Apple ID passwords are requested.
- [Services.kt](app/src/main/java/dev/homecentre/Services.kt) defines HomePort and AgentPort. Replace the adapters in Hub to use other backends. This build uses [Home Assistant REST](https://developers.home-assistant.io/docs/api/rest/) and a single-turn JSON chat contract.
- [Tablet.kt](app/src/main/java/dev/homecentre/Tablet.kt) handles local playback and timers. [Phone.kt](app/src/main/java/dev/homecentre/Phone.kt) and [phone.html](app/src/main/assets/phone.html) implement the temporary local remote.
- Hardware motion, camera recognition, native AirPlay reception and permanent remote access require separate work. This version assumes the manual two-link arm.

## Build and check

Use JDK 17 and Android SDK 36. Set ANDROID_HOME or use Android Studio's local.properties. Run from this folder on Windows.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
```

The debug APK is generated in `app/build/outputs/apk/debug/`. Tests cover a loopback HTTP client, device commands, timers, endpoint validation, profile persistence and tablet rendering. Robolectric downloads Android test runtimes on the first run and saves the rendered tablet view to `app/build/tablet.png`.

On Windows, if Robolectric reports a missing path containing `%20`, use the short path for the Maven cache.

```powershell
$shortHome = (New-Object -ComObject Scripting.FileSystemObject).GetFolder($env:USERPROFILE).ShortPath
.\gradlew.bat testDebugUnitTest "-PtestMavenRepo=$shortHome\.m2\repository"
```

For the on-device interaction test, use a fresh emulator with the default Household profile and run `ProfileFlowTest` from Android Studio. This creates and switches profiles, exercises Android Keystore bindings, saves a recipe, switches back and removes its test profile. Use **Device Manager → Home Centre Tablet** to launch the local Android 16 virtual tablet. Its 1920 × 1280 display is configured at 260 dpi. Networking on the emulator is virtualised. Test phone pairing, NFC and audio hardware on a physical device.

Before buying the tablet, verify speaker quality, battery condition, simultaneous charging, screen brightness, keep-awake behaviour and actual Apple Music transport controls on its specific Android build. Test the optional integrations with a non-critical light and a dedicated test agent before connecting personal accounts.
