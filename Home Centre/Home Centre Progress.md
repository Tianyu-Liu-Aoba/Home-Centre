# Home Centre progress

*Design snapshot · 29 December 2026 · Android 0.11 · private debug build 11*

> **30 December update** · The shared connections build is now installed on the Lenovo TB710FU. See the [project README](../README.md) for the latest tablet checks and [sharing instructions](../HomeCentreAndroid/README.md#share-api-keys-between-profiles). The notes below record the earlier design and testing milestones.

**The Android prototype is ready for a physical tablet trial.** The latest emulator build supports continuous scrolling across the widget wall in every direction. The next decision is which second-hand tablet to buy. The arm and base still depend on the weight and balance of the assembled display.

[[Home Centre Ideas|Original brief and sketches]] · [Android setup and controls](../HomeCentreAndroid/README.md) · [Plugin authoring guide](../HomeCentreAndroid/plugins/README.md)

## What changed on the wall

![[Attachments/Home Centre 0.11/Focus-timer-preview.png|760]]

*A running kitchen timer in the emulator. Smaller previews show live summaries, so the remaining time stays visible when another widget takes focus.*

| Version | Interaction |
| --- | --- |
| 0.9 | Established the two-dimensional grid with a smaller focus area, larger summaries and matching playback icon sizes. |
| 0.10 | Switched to the widgets and plugins on each profile’s dashboard. Dragging exposed stretching and snap-back as the grid rearranged itself. |
| 0.11 | Keeps the grid continuous through horizontal, vertical and diagonal pans. A flick coasts briefly and settles on the nearest widget. Smaller, dimmer copies around the centre share the same data. |

Open **Appearance → Focus wall**. Tap a preview to bring up to four widgets into focus, double-tap to isolate one, or hold and drag to swap positions. **+** adds a widget to both views. The grid button restores the dashboard with its own sizes and pins.

![[Attachments/Home Centre 0.11/Focus-wall-demo.mp4|760]]

*Horizontal and diagonal pans on the Android emulator. The software-rendered recording is choppy. Tablet performance remains unmeasured.*

[[Attachments/Home Centre 0.11/Focus-wall-preview.png|Media in focus]] · [[Attachments/Home Centre 0.11/Focus-four-preview.png|Four widgets in focus]]

## Everyday use

- **Dashboard** — Long-press to rearrange, resize, add or pin cards. Unpinned cards can respond to playback, timers, notifications and agent replies. Swipe right for Smart devices and left for Apps.
- **Appearance** — Choose one analogue or digital clock, wallpaper-derived colours, icon tint and fonts per profile. IBM Plex Sans and Serif are bundled. Glass tiles use blur on Android 12 and later and translucency on older releases.
- **Kitchen and calendar** — Set timers with scroll wheels or presets, save recipes and links, and check weather by city. Import an iCalendar file for a snapshot or subscribe by HTTPS or webcal for hourly updates while the dashboard is open.
- **Household stock** — Open **Control centre → Plugin marketplace → Household stock → Preview & install**. Try four kitchen rolls with a threshold of two. Using two triggers the low-stock state and an optional local notification. Restocking above two clears the warning and re-arms the alert. Hiding keeps counts. Uninstalling deletes that profile’s inventory.
- **Custom plugins** — Create, preview, import and export declarative JSON plugins. Exports contain the definition only. The marketplace runs locally and accepts no executable code.

## Connections and privacy

The official Apple Music app handles sign-in and playback. Home Centre controls Android media sessions with permission. Online lyrics through LRCLIB are opt-in.

**Music → … → Keep AirPlay and Cast on** starts both listeners with a silent service notification. Playback can stay behind the dashboard. AirPlay accepts connections without a password on the local network. Use trusted Wi-Fi only. For track details and album art, choose Home Centre from the music app’s AirPlay output menu. Experimental Cast accepts compatible public HTTPS media links. Android screen mirroring, stock YouTube and protected playback are unsupported.

Optional HTTPS connections support Home Assistant lights, switches, fans and scenes, plus single-turn agent questions. A QR code or writable NFC tag opens a ten-minute phone remote over HTTP on trusted Wi-Fi. It can control playback, send text for review and operate one selected light.

Profiles separate layouts, calendars, inventory and service connections. Anyone at the tablet can switch profiles. Timers, Android media and the receivers are shared. Use separate Android users for private app logins where supported.

**Profiles → Face recognition** supports manual scans or optional automatic switching. Fast mode keeps the front camera on while the dashboard is active and keeps the screen awake on external power. Balanced and Light changes only use shorter camera sessions. YuNet and SFace run locally. Each person can save or remove their encrypted template. The app keeps no photos. A photo can also match, so use this for personalisation only. Voice matching remains future work.

## Evidence and next checks

| Recorded run | Result |
| --- | --- |
| 27 December · Android 0.11 | Debug build succeeded. All 31 JVM tests passed across seven suites. Both FocusWallTest cases passed on the Home Centre Mosaic emulator. |
| 29 December · FocusLayoutTest | All seven layout checks passed, including grid continuity, direction changes and flick distance. These seven are part of the 31 above. |

An earlier emulator run also passed seven stock, marketplace and widget checks. Physical testing should cover the following.

1. Compare the [[Home Centre Ideas#First hardware shortlist|Xiaomi Pad 6 Pro and OPPO Pad 2]]. Check charging under load, battery health, brightness, speakers, Apple Music account switching and the actual audio output for lossless and Atmos.
2. On trusted Wi-Fi, test discovery from family phones, AirPlay pairing, compatible Cast links, screen-off playback and recovery after reboot. Check timer and stock alerts with Android permissions enabled.
3. [[Home Centre Ideas#Moving-mass estimate|Weigh the assembled display]] with its cradle, grips and cable. Locate the balance point before choosing [[Home Centre Ideas#Torque hinges and grips|hinges and grips]]. Mock up the manual two-link arm and check tap wobble, cable clearance and tipping at full reach.
