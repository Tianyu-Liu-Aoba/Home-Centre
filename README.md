# Home Centre

Home Centre turns an Android tablet into a shared household dashboard. Keep a recipe open beside a kitchen timer, control music from a phone and check which supplies are running low. Each person can choose their own widgets, layout, colours and fonts.

[Releases](https://github.com/Tianyu-Liu-Aoba/Home-Centre/releases) · [Android guide](HomeCentreAndroid/README.md) · [Plugin guide](HomeCentreAndroid/plugins/README.md) · [Focus wall demo](HomeCentreAndroid/Focus-wall-demo.mp4) · [Hardware sketches](Home%20Centre/Home%20Centre%20Ideas.md#original-sketches)

![Four widgets in focus on the emulator, with a timer, calendar, clock and media controls surrounded by dimmed previews](HomeCentreAndroid/Focus-four-preview.png)

*Focus wall on a tablet emulator. Drag in any direction to bring other widgets into view.*

## Home Centre 0.12

- **Resize and expand tiles.** Keep up to four tiles in focus, drag their corners to resize them, and expand any tile to full screen. The tile grows from its position on the wall and shrinks back when you exit. [Focus wall](HomeCentreAndroid/README.md#focus-wall)
- **Cook with several timers.** Import recipes from PDF, photos, HTML, MHT or pasted text. Scale portions, start suggested timers from individual steps, and keep the current step and ingredient checkmarks when you switch between the tile and full screen. [Cooking guide](HomeCentreAndroid/README.md#cooking-from-a-recipe)
- **Set up a shared tablet.** Choose Home Centre as the Android Home app, personalise the dashboard by profile, and opt into local face switching. Profiles can share stock lists and connections to Home Assistant or an agent. [Profiles and sharing](HomeCentreAndroid/README.md#share-features-between-profiles)
- **Open Bilibili in the app.** The Apps page accepts video links and BV or AV codes. Bilibili links shared to Home Centre can be saved or opened in its viewer. [Bilibili](HomeCentreAndroid/README.md#bilibili)

## Try it

Open **HomeCentreAndroid** in Android Studio. The app uses Kotlin, Jetpack Compose and Material 3 Expressive. It runs on Android 9 or later without root. Use a 64-bit ARM tablet or an x86-64 emulator for the bundled receivers.

With JDK 17 and Android SDK 36 configured, run these commands in PowerShell from the repository root.

```powershell
Set-Location .\HomeCentreAndroid
.\gradlew.bat assembleDebug testDebugUnitTest
```

Run the **app** configuration in Android Studio or install the generated `HomeCentreAndroid/app/build/outputs/apk/debug/app-debug.apk` on your test device. See [Build and check](HomeCentreAndroid/README.md#build-and-check) for emulator tests.

### A first session without accounts

1. Open **Appearance → Focus wall**. Tap **+** to add **Timer** and **Recipes**.
2. Focus **Recipes**, choose **Import recipe**, paste a recipe with **Ingredients** and **Method** headings, and tap **Save and cook**.
3. Tap the Timer preview to focus it alongside the recipe. Use the recipe tile’s full-screen button to read a step, then press Back to return to both tiles.
4. In **Control centre → Plugin marketplace**, install **Household stock**. Add four kitchen rolls and set **Low at** to two. Tap minus twice to see the warning. Allow notifications for alerts outside the app.

## Explore the project

| Area | What you can do |
| --- | --- |
| [Dashboard and Focus wall](HomeCentreAndroid/README.md#focus-wall) | Arrange adaptive cards or pan across an infinite wall. Keep up to four resizable windows in focus, each with its own navigation. |
| [Cooking](HomeCentreAndroid/README.md#cooking-from-a-recipe) | Search recipe sites, ask an agent for ideas or import your own recipe. Follow the steps and check off ingredients offline. |
| [Calendar and weather](HomeCentreAndroid/README.md#widgets-and-apps) | Import an iCalendar file, subscribe to a calendar feed and choose a forecast city without GPS. |
| [Profiles](HomeCentreAndroid/README.md#switch-by-face) | Switch manually, confirm a local face match or opt into automatic switching. Profiles personalise the dashboard. Anyone at the tablet can select one. |
| [Music and casting](HomeCentreAndroid/README.md#receiving-media) | Control Android playback, view optional lyrics and set up receivers. LeanCast adds DLNA. |
| [Home and agents](HomeCentreAndroid/README.md#first-run) | Configure Home Assistant and an agent per profile or [share API keys](HomeCentreAndroid/README.md#share-api-keys-between-profiles). The [temporary phone remote](HomeCentreAndroid/README.md#phone-remote) supports playback, text and a selected light. |
| [Plugin marketplace](HomeCentreAndroid/plugins/README.md) | Create and share JSON widgets with native controls. Import [Reading goals](HomeCentreAndroid/plugins/reading-goals.json) as a working example. |

Use the receivers and phone remote only on trusted Wi-Fi. AirPlay accepts connections without a password. Cast supports compatible public HTTPS media links and excludes protected streams, Android mirroring and Apple Music casting. The ten-minute phone remote uses unencrypted HTTP.

## Compatibility and verification

Home Centre runs on stock Android 9 and later. The app was tested on a Lenovo TB710FU and a tablet emulator. See the [Android guide](HomeCentreAndroid/README.md#physical-tablet-checks) for build verification and integration limits.

See the [third-party sources and licences](HomeCentreAndroid/THIRD_PARTY.md) for the bundled libraries, models and fonts.

The [Obsidian vault](Home%20Centre/) holds the [original design and manual two-link arm calculations](Home%20Centre/Home%20Centre%20Ideas.md) and an [earlier progress snapshot](Home%20Centre/Home%20Centre%20Progress.md). The shortlist and weight estimates predate the Lenovo trial. Measure the actual tablet, cradle, grips and cable together before sizing the hinges and base.

## Licence

Home Centre’s own code is licensed under [GPL-3.0-only](LICENSE). Bundled components retain their respective [licences](HomeCentreAndroid/THIRD_PARTY.md). The corresponding source archive is available alongside the APK on [GitHub Releases](https://github.com/Tianyu-Liu-Aoba/Home-Centre/releases).
