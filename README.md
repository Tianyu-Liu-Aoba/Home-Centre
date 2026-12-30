# Home Centre

Home Centre turns an Android tablet into a shared household dashboard. Keep a recipe open beside a kitchen timer, control music from a phone and check which supplies are running low. Each person can choose their own widgets, layout, colours and fonts.

[Android guide](HomeCentreAndroid/README.md) · [Plugin guide](HomeCentreAndroid/plugins/README.md) · [Focus wall demo](HomeCentreAndroid/Focus-wall-demo.mp4) · [Hardware sketches](Home%20Centre/Home%20Centre%20Ideas.md#original-sketches)

![Four widgets in focus on the emulator, with a timer, calendar, clock and media controls surrounded by dimmed previews](HomeCentreAndroid/Focus-four-preview.png)

*Focus wall on the tablet emulator, 27 December 2026. Drag in any direction to bring other widgets into view.*

## What’s new in 0.11

- **Set up one connection for several people.** In Agent or Home Assistant settings, choose **Share with other profiles**. Switch profiles and choose **Use [name]’s connection**. Changing the original key updates every linked profile. Each person keeps their own saved items and can return to their previous connection. [Sharing guide](HomeCentreAndroid/README.md#share-api-keys-between-profiles)
- **Switch profiles hands-free.** Enrol a face on the tablet, then choose manual confirmation or opt into automatic switching. Fast mode keeps scanning across dashboard layout changes. The camera badge shows when it is scanning or sees multiple faces. Face matching runs locally and anyone can still select a profile manually. [Camera modes](HomeCentreAndroid/README.md#automatic-switching)
- **Cook from a book, photo or saved page.** Import up to 12 consecutive PDF pages, select photos in reading order or open an HTML, MHT or MHTML file. The tablet recognises Chinese and Latin text locally. Check the quantities before saving. [Recipe imports](HomeCentreAndroid/README.md#import-a-cookbook-or-saved-page)
- **Keep your place while multitasking.** Resize a focused recipe beside a timer, expand it to read a step, then go back with the checkmarks intact. The [media card](HomeCentreAndroid/Media-controls-preview.png) supports seeking on compatible players and expands into a record player with [optional lyrics](HomeCentreAndroid/README.md#lyrics).

## Try it

Open **HomeCentreAndroid** in Android Studio. The app uses Kotlin, Jetpack Compose and Material 3 Expressive. It runs on Android 9 or later without root. Use a 64-bit ARM tablet or an x86-64 emulator for the bundled receivers.

With JDK 17 and Android SDK 36 configured, run these commands in PowerShell from the repository root.

```powershell
Set-Location .\HomeCentreAndroid
.\gradlew.bat assembleDebug testDebugUnitTest
```

Run the **app** configuration in Android Studio or install the generated `HomeCentreAndroid/app/build/outputs/apk/debug/app-debug.apk` on your test device. See [Build and check](HomeCentreAndroid/README.md#build-and-check) for emulator tests.

### A first session without accounts

1. Long-press a dashboard card. Add **Timer** and **Recipes & notes**, then pin any cards you want to keep in place.
2. Open **Recipes & notes → Import recipe**. Paste a recipe with **Ingredients** and **Method** headings and choose **Save and cook**.
3. Turn on **Appearance → Focus wall**. Double-tap the recipe preview, then tap the timer preview to put them side by side. Triple-tap a tile to expand it. Back returns to the same selection.
4. In **Control centre → Plugin marketplace**, install **Household stock**. Add four kitchen rolls and set **Low at** to two. Tap minus twice to see the warning. Allow notifications for alerts outside the app.

## Explore the project

| Area | What you can do |
| --- | --- |
| [Dashboard and Focus wall](HomeCentreAndroid/README.md#focus-wall) | Arrange adaptive cards or pan across an infinite wall. Keep up to four resizable windows in focus, each with its own navigation. |
| [Cooking](HomeCentreAndroid/README.md#cooking-from-a-recipe) | Search recipe sites, ask an agent for ideas or import your own recipe. Follow the steps and check off ingredients offline. |
| [Calendar and weather](HomeCentreAndroid/README.md#widgets-and-apps) | Import an iCalendar file, subscribe to a calendar feed and choose a forecast city without GPS. |
| [Profiles](HomeCentreAndroid/README.md#switch-by-face) | Switch manually, confirm a local face match or opt into automatic switching. Profiles personalise the dashboard. Anyone at the tablet can select one. |
| [Music and casting](HomeCentreAndroid/README.md#receiving-media) | Control Android playback or keep AirPlay and experimental Cast listening together in the background. Bilibili and DLNA use a separate LeanCast app. |
| [Home and agents](HomeCentreAndroid/README.md#first-run) | Configure Home Assistant and an agent per profile or [share API keys](HomeCentreAndroid/README.md#share-api-keys-between-profiles). The [temporary phone remote](HomeCentreAndroid/README.md#phone-remote) supports playback, text and a selected light. |
| [Plugin marketplace](HomeCentreAndroid/plugins/README.md) | Create and share JSON widgets with native controls. Import [Reading goals](HomeCentreAndroid/plugins/reading-goals.json) as a working example. |

Use the receivers and phone remote only on trusted Wi-Fi. AirPlay accepts connections without a password. Cast supports compatible public HTTPS media links and excludes protected streams, Android mirroring and Apple Music casting. The ten-minute phone remote uses unencrypted HTTP.

## Prototype status

**0.11 is a private debug build.** On 30 December 2026 the Lenovo TB710FU received the build with shared connections, automatic profile switching and expanded recipe imports. The installed APK matched the tested build and launched successfully. See [verification and remaining tablet checks](HomeCentreAndroid/README.md#physical-tablet-checks) for test coverage and the exact build identifier.

Review the [third-party sources and licences](HomeCentreAndroid/THIRD_PARTY.md) before distributing a build. The repository includes prebuilt receiver libraries. A full native source distribution is still outstanding.

The [Obsidian vault](Home%20Centre/) holds the [original design and manual two-link arm calculations](Home%20Centre/Home%20Centre%20Ideas.md) and an [earlier progress snapshot](Home%20Centre/Home%20Centre%20Progress.md). The shortlist and weight estimates predate the Lenovo trial. Measure the actual tablet, cradle, grips and cable together before sizing the hinges and base.
