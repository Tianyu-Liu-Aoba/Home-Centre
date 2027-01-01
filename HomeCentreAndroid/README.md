# Home Centre for Android

Home Centre 0.12 is a Kotlin and Jetpack Compose dashboard for tablets running Android 9 or newer. It runs on stock Android without root. The dashboard starts with four resizable tiles. Android 12 and newer support backdrop blur. Older tablets use translucent surfaces.

[Project overview](../README.md) · [Profiles](#switch-by-face) · [Plugins](#plugin-marketplace) · [Focus wall](#focus-wall) · [Recipes](#cooking-from-a-recipe) · [Receivers](#receiving-media) · [Build and check](#build-and-check)

See [Releases](https://github.com/Tianyu-Liu-Aoba/Home-Centre/releases) for versioned downloads and [Build and check](#build-and-check) to build from source. The [Obsidian progress note](../Home%20Centre/Home%20Centre%20Progress.md) records an earlier revision.

## First run

1. Install the APK for this version or [build from source](#build-and-check). Open **Home Centre**. Notes, timers, app brightness and media volume work offline. To use the tablet as a dedicated dashboard, open **Settings → Default home app** and select Home Centre in Android.
2. Tap the profile initial at the bottom right to create a profile. Profiles are personalisation, and anyone at the tablet can switch between them. Use separate Android users where available for private app logins. Switching Home Centre profiles leaves the Android media session and kitchen timer shared.
3. Tap the three dots on Music, then **Playback access** if you want song details and transport controls. Android grants broad notification access. The app queries active media sessions. If you also opt into notification summaries it groups eligible notifications by app without reading their text. Use the play button to launch or install Apple Music. Playback controls depend on the current player. Sign-in, audio fidelity, spatial audio and library access belong to the player. FCast and Android screen casting open separate software. See receiver setup below.
4. Open **Control centre → Timer** to set hours, minutes and seconds or select a preset. Start more timers from the same panel. Each countdown has its own controls. The alarm repeats for up to 30 seconds at Android’s Alarm volume. Stop it in the tile or notification. Android may delay an alert if exact alarms are disabled. Changing the device clock can shift deadlines. Reboot and force-stop cancel scheduled alerts.
5. **Saved** accepts recipes, text and links, including Android's share menu. Saved items use private app storage. They are readable by anyone who selects that profile.
6. **Control centre → Home Assistant** accepts a Home Assistant HTTPS base URL and long-lived access token. Use a dedicated low-privilege Home Assistant user. The app reads states and calls services for lights, fans, switches and scenes. It refreshes on resume, on request and after a command. No test or simulated devices are inserted.
7. In **Agent → Connect agent → Provider**, choose OpenAI, Claude (Anthropic), Gemini (Google), DeepSeek, Mistral or Groq. Each preset fills in the Chat Completions URL and a suggested model. Enter the provider’s API key, change the model if needed and tap **Save**. Switching providers clears the key you typed. Each profile has one agent connection. For other servers, choose **Custom** and enter the full HTTPS Chat Completions URL, model and optional bearer key. URLs must have a trusted TLS certificate. A private HTTPS service reachable via a VPN works without public port forwarding. Your agent receives up to eight recent exchanges in the current chat with each question. **Clear**, switching profiles or replacing the connection clears the conversation. You can save individual replies as notes.

## Share features between profiles

Open **Profiles → Shared features** to offer a stock list, join another profile’s list, or open Agent and Home Assistant sharing settings. Everyone using the same stock list can update quantities. If the owner stops sharing, each profile returns to its own list.

### Share API keys between profiles

1. In the profile with the saved key, open **Agent → Agent settings** or **Home Assistant settings** and tap **Share with other profiles**. For a new connection, turn on the same switch before saving.
2. Switch to a second profile. In the same service’s settings, choose **Use [name]’s connection**. Repeat for each profile that needs access. Agent and Home Assistant sharing work independently.
3. Change the key in the original profile to update it for everyone linked to that connection. Choose **Stop sharing** there to unlink everyone, or leave from an individual profile with **Return to my connection** or **Stop using shared connection**.

Sharing starts off. The linked profile uses the original profile’s endpoint, model and key, including for recipe requests. Usage counts against the same provider account. Home Assistant shares the same device permissions. Chat history, saved recipes and other profile data stay separate. Anyone at the tablet can switch profiles.

Each link stores only a profile ID. Any previous personal connection stays encrypted and becomes active again when the link ends. Disconnecting the original connection or deleting its profile ends all its links. A borrowed connection cannot be shared again.

## Switch by face

1. Select your own profile. Open **Profiles → Face recognition** from the profile initial or the Focus wall menu.
2. Tap **Set up face** and allow camera access. Look at the front camera alone in good light, then tap **Save face**. Repeat for each person who wants to opt in.
3. From any profile, open **Face recognition → Switch by face**. Check the suggested name and tap **Switch** within ten seconds. **Stay here** keeps the current profile.
4. To forget a scan, select that profile and choose **Face recognition → Remove face**. Removing the profile also clears its template.

Manual scans end on a result, cancellation, leaving the app or after 20 seconds. Stop phone sharing before scanning. The bundled YuNet and SFace models work offline from first use. Frames stay in memory. The app stores only a numeric template encrypted using Android Keystore and never sends frames or templates to a server.

Matching requires a single face and three consistent readings. Choose manually if there is no confident match or the camera is unavailable. This shortcut has no liveness check. A picture may match and anyone at the tablet can still choose any profile.

### Automatic switching

After saving a face, enable **Profiles → Face recognition → Switch automatically**. This tablet-wide setting starts off. When enabled, the dashboard switches directly to a confident match without a confirmation prompt. Automatic switching requires higher similarity and a wider lead over the next profile than a manual scan. Unknown faces and groups leave the current profile unchanged. Removing the final template turns the feature off.

| Mode | How it works |
| --- | --- |
| Fast (default) | Keeps the front camera open on the dashboard and keeps the display awake while plugged in. Checks roughly every 750 ms when idle and every 250 ms while confirming a candidate. |
| Balanced | Opens the camera for up to five frames or four seconds. Waits ten seconds between scans unless a light change triggers an earlier check. |
| Light changes only | Waits for an ambient light change before opening the camera. Available on tablets with a light sensor. May miss arrivals in steady light. |

Fast mode starts as soon as the dashboard or Focus wall is visible with a saved face. Its camera badge changes from **Starting camera** to **Scanning** once the app processes frames. **Move closer**, **No match** and **Multiple faces** explain why a scan has not switched profiles. **Recognised** can also mean that the right profile was already selected.

Fast mode keeps processing frames through layout and profile changes. A manual profile choice holds the selected profile for three seconds, an automatic change for two seconds, and a touch for 1.5 seconds. The camera closes when Home Centre loses focus, you open a panel or switch pages, or phone sharing starts. The light sensor never selects a profile.

## Plugin marketplace

Open **Control centre → Plugin marketplace** to browse the offline catalogue, install a JSON file or create your own interactive tile. Try [Reading goals](plugins/reading-goals.json) or follow the [plugin authoring guide](plugins/README.md). Preview a tile, review its destinations and tap **Install**. Scroll down on the dashboard to find the new tile. Long-press to rearrange or resize it.

Under **Installed**, use the switch to hide a tile without losing progress. The pencil edits its source, the share button exports a JSON copy and the bin uninstalls it from this profile. Raise the version when editing. Only install files from trusted sources.

### Household stock

Open **Control centre → Plugin marketplace → Household stock → Preview & install**. Try the example counters, then tap **Install**. The new inventory starts empty. Choose **Add item**, enter a name, remaining count and threshold, then tap **Save item**. Use the pencil to edit or remove a supply.

For example, set kitchen rolls to 4 with **Low at** set to 2. Tap minus twice on the tile or the stock page. Home Centre highlights the item and sends a local notification when the count reaches 2. Tap the alert or the tile heading to open the list. Use **Low stock** to filter it. The plus button records a restock. Going above 2 clears the alert and allows another one next time.

Each profile keeps its own list on the tablet. Quantities are updated manually. The threshold includes zero. Turning off an item's notifications keeps its visual warning. If Android blocks alerts, allow them from the stock page. The notification channel is **Low stock**. Hiding the tile keeps the list accessible in Control centre. Uninstalling deletes the inventory for that profile.

### Appearance

The shared Material 3 Expressive theme uses graphite surfaces, shaped icons, rounded navigation and wallpaper accents. **Control centre → Settings → Follow Android light and dark mode** lets each profile switch the panels and dialogs to the system preference. Wallpaper tiles keep a dark translucent backdrop for contrast.

## Focus wall

[Scrolling demo](Focus-wall-demo.mp4) · [Timer](Focus-timer-preview.png) · [Media](Focus-wall-preview.png) · [Four widgets](Focus-four-preview.png)

Use the dashboard button beside the palette or open **Appearance → Focus wall**. This optional view keeps its order and focus selection separately for each profile. The grid button at the top left restores the normal dashboard, including its original sizes and pins.

- The wall uses the widgets and plugins on this profile’s dashboard. Use **+** to add a tile to both views. Removing a widget in the dashboard editor also removes it from the wall.
- Drag in any direction, including diagonally. Release to bring the highlighted widget into focus. A short swipe moves one tile. If you drag to a repeat of the current widget, the wall highlights a different neighbour along your swipe. Tiny movements keep your selection.
- Smaller, dimmed previews repeat around the centre. Only the selected tile’s block rearranges to make room for it. Other blocks keep their shapes as you pan. Repeated tiles share the same data. For example, all timer previews show the same countdown. In the calendar widget, tap Local weather or the page dots to change pages.
- The timer preview shows the time remaining in large digits. Other summaries include the next event, current track, low supplies, device counts and plugin progress. Notification summaries respect your profile setting.
- Tap a preview to add it to the centre. Up to four tiles can stay in focus. Double-tap a tile to focus it alone or choose **Unfocus** in its actions to remove it from the centre.
- The tile actions include **Small**, **Standard**, **Large** and **Extra large** presets. Sizes are relative when several windows share the centre. Each profile remembers its choices independently of the grid.
- Focused tiles can show controls and forms inside their frames. Use **Back** in the tile actions to return from a form. Expanding a recipe and returning keeps its cooking step and checkmarks.
- When the on-screen keyboard opens, the active card expands above it at normal reading size. Tap the keyboard icon in the card header, tap outside the card or dismiss the keyboard to restore the layout and keep your draft.
- The selected wallpaper colour carries through to tile borders, controls and cooking highlights. Full-screen music still uses the album cover for its palette.
- Tap a focused tile’s title or empty space to show its actions. Drag any corner to resize it. Spread two fingers on a focused tile, triple-tap it, or use the full-screen button to expand it. The tile animates from its position on the wall. **Exit full screen** or Android Back shrinks it back and restores the wall controls. Use **Remove** to take a tile out of the layout and **+** to add it back.
- **Open chat** on the Agent tile opens a full chat page with the conversation above a message box.
- Full screen shows a large clock or countdown, the calendar beside the weather on wide tablets, and the complete saved items, chat, device or stock views. Activity follows the selected card. Plugins retain their controls.
- Hold and drag a preview or a focused tile onto another tile to swap their positions. Dropping on the central area replaces the tile underneath.
- Open the top-right menu for Settings, Appearance, Profiles, Phone remote and Control centre. The bottom arrows open Smart devices and Apps. Choose Widgets to return.
- On the [media tile](Media-controls-preview.png), the wave shows elapsed time and the straight line shows what remains. Tap or drag to seek when the player supports it. Open **…** for receiver settings or to stop a Cast session.

## Cooking from a recipe

Open **Recipes & notes → Find recipes** to ask your agent for a dish. Try “A quick mushroom dinner for two”, then “Make it dairy-free”. The tablet uses the agent’s keywords to suggest related recipes saved in this profile without uploading the collection. Review the suggested ingredients and method before choosing **Save and cook**. Saved AI suggestions are labelled. Recipe chat is separate from general chat and ends when you close it.

Choose **Search sites** to search RecipeTin Eats, Good Food and BBC Food together or individually. **Find published recipes** in a chat fills in suggested search terms. Edit them before tapping **Search recipes**. The selected sites receive those terms. Open a result to review the original recipe before saving. **Search the web** and **Xiachufang** open in your browser. You can paste a link from any HTTPS recipe site into **Import recipe**.

In either chat, tap the microphone, speak, check the transcript and tap **Send**. Android’s speech app handles the audio and may use its own online service. You can type if a speech app is unavailable.

### Import a cookbook or saved page

Open **Recipes → Import recipe → Choose files**. Select one PDF, HTML or MHT file, or up to 12 photos in reading order. The same importer is available from **Recipes & notes**.

| Source | How to import |
| --- | --- |
| **PDF** | Open an unlocked PDF up to 200 MB. For cookbooks longer than 12 pages, select up to 12 consecutive pages containing one recipe. |
| **Photos** | Select up to 12 clear photos. Include the title, quantities and full method in reading order. |
| **HTML** | Select a saved page up to 12 MB or paste its HTML. Home Centre extracts recipe data or visible text locally without running page scripts. |
| **MHT** | Select a browser archive ending in `.mht` or `.mhtml`. Home Centre looks for the main HTML page within the first 200 MB and reads up to 12 MB of decoded HTML. It skips embedded images and styles. Review the extracted text before saving. |

Android 15 and later can read embedded PDF text. For photos, scanned pages and PDFs on older versions, the tablet recognises Chinese and Latin text locally. Keep the extracted text within 24,000 characters. Check quantities and line breaks before saving. **Organize with my agent** starts off for each file.

### Import a link or text

Open **Recipes & notes → Import recipe**. Paste an HTTPS recipe link, such as the [BBC apple crumble](https://www.bbc.co.uk/food/recipes/applecrumble_2971), or paste the full recipe with **Ingredients** and **Method** headings. You can also open a saved link or note and choose **Turn into recipe**. **Save and cook** reads structured recipe data locally. If a site blocks access, paste its recipe text.

For Xiachufang (下厨房), choose **Open Xiachufang to verify** if the site requests a slider check. Complete it yourself. When the recipe is visible, tap **Read recipe**. If the site won't open, paste the recipe with its **用料** and **做法** headings. Recipe titles, ingredients and steps retain their original language.

If you have connected an agent, **Organize with my agent** sends the recipe or extracted page text to that profile’s agent. It selects source lines on unstructured pages and identifies ingredients for each step. The current step’s ingredients appear first, with separate highlights. Checkmarks stay with their ingredients as the list changes. Check the selection against the source, especially for pages containing several recipes. You can reimport the original without the agent.

The cooking view keeps the screen awake. Use **Portions** to scale by yield or by the amount of an ingredient you have. Start a suggested countdown from the **Timer** button on a step with a duration. Check off ingredients, adjust instruction size with the text buttons, and move one step at a time with **Back** and **Next**. Tap **More** to continue reading a long step. On a narrow screen tap **Ingredients** to switch views. The original link or text and the prepared steps stay in this profile for offline use. Editing the source clears the prepared steps.

## Widgets and apps

From the central widgets, swipe right for **Smart devices** on the left, or swipe left for installed apps. The bottom navigation also selects pages. The device page uses your Home Assistant connection and filters lights, switches, fans and scenes. Scroll inside recommendations or tap the arrow to browse. The sliders button opens the control centre. The palette button selects Lagoon, Sunset or a personal photo. Tap the clock to switch between analogue and digital. Each profile remembers its clock and wallpaper. Open **Appearance → Typography** for interface, heading and clock/timer families, weight, scale, preview and reset. **Use interface font everywhere** applies one family to all three roles. Some families have fewer distinct weights. Recommendations use local rules based on time, recent items, timers and available home scenes.

**Upcoming → +** accepts read-only iCalendar subscriptions over HTTPS, including webcal URLs upgraded to HTTPS, or a one-time .ics import. Use a direct calendar feed rather than a calendar's web page. Feed URLs can include private access codes. Calendar contents and links are encrypted using the Android Keystore. Anyone who switches to the profile can read its events. The app checks subscriptions hourly while open and supports manual refresh. A failed refresh leaves the last readable copy in place. Remove a calendar in the same panel. Events stay inside the app.

The agenda shows upcoming and ongoing items through the next 90 days, with a seven-day lookback for ongoing events. It uses [Biweekly](https://github.com/mangstadt/biweekly) for iCalendar parsing, including recurrence and exceptions. The prototype accepts one VCALENDAR per input, limits files to 5 MiB and skips support for sub-hourly recurrence. Swipe up inside the calendar tile or tap Local weather to choose a city. City search and forecasts use [Open-Meteo](https://open-meteo.com/). No GPS access is requested.

### Bilibili

Open **Apps → Bilibili**. Enter a video URL, a `b23.tv` share link, a BV code or an AV code, then tap **Watch video**. In the viewer, **Embedded player** switches to Bilibili’s embedded playback page. **Open in Bilibili** opens the link externally. When reviewing a Bilibili link in Saved, choose **Watch in Home Centre** to open the same viewer. Playback depends on the clip, region and device. The viewer loaded on the Lenovo test tablet, but media requests failed for the two clips tested there.

## Colours and live cards

Long-press a card and drag it onto another card to swap them. Hold and release to enter the editor without moving anything. Drag a coloured corner to change the row width split and the shared row height. On narrow screens drag vertically to set the individual height. The pin keeps a card in place during automatic changes. For the activity card, tap its name to pin the timer, agent, notifications or suggestions even when idle. Notification access remains opt-in. Choose **Done** to save for this profile, **×** to discard or **Reset layout → Done** to restore automatic placement and sizing. Open a panel such as the timer to see the dashboard blur behind it on Android 12 and later.

In the editor, tap **Add tile** to add Timer, Recipes, Weather, Agent, Notifications, Smart devices or Recipes & notes. The Recipes tile lists saved recipes with quick access to finding, importing and cooking. Timer controls the shared kitchen countdown. The extra tiles appear below the four original cards. Scroll by dragging outside the edit labels, then drag a label onto another card or tap the up arrow to bring it forward. The last tile spans the row when there is an odd number. Use the × above an extra tile to remove it from this profile’s layout. Its data stays intact. A dedicated timer, agent or notification tile takes that activity out of automatic rotation. An explicit activity pin still wins.

Open **Appearance** to choose Lagoon, Sunset or a photo. **Pick from wallpaper** samples the wallpaper locally, groups similar colours and ignores tiny patches. Dominant picks the largest group. Colourful balances colour intensity with area. Darkest and Lightest use luminance. Most saturated and Least saturated use HSV saturation. Most vivid uses HSV value. You can also tap a swatch directly or use Classic. Automatic methods follow wallpaper changes.

**Palette** offers the nine Material schemes and a local Smart option that chooses Neutral, Tonal spot or Fidelity by chroma. The [Dux Shell source modes and palette names](https://github.com/duxlabs-dev/dux-shell/blob/9b8399966ab3a56125fc1da1e0175c5fb624e738/quickshell/Common/Theme.qml#L326-L347) inspired these controls. The rendering uses Android Material colour utilities. The chosen tones apply to the dashboard, app grid, controls, panels and receiver screens. Launcher icons use their monochrome layer if available, with a two-tone fallback. Artwork and video retain their original colours. The optional Android system-colour override in Settings affects Material surfaces until you pick a new colour.

**Set Android home wallpaper** asks for confirmation before changing the Android user's wallpaper. Android and the installed launcher control system colours and themed icons outside this app.

**Control centre → Settings → Adaptive cards** changes the dashboard per profile. On a wide screen, media gains space during playback. The adjacent tile can show a running or paused timer, a pending agent response, notification summaries or suggestions. The buttons at the foot of the tile let you switch. Timers take priority in the last minute and for 90 seconds after expiry. Agent answers stay on the agent page. Smaller screens move active cards upwards.

**Notification summaries** is off by default and requires Android notification access. While the dashboard is visible it shows app names and counts for clearable notifications from the current Android user, excluding secret, service, media, group summary and Home Centre notifications. Home Centre profiles share that Android user’s notifications. Tap an app to open it if available. The app stores no notification history.

## Receiving media

This build targets 64-bit ARM tablets and x86-64 emulators. Connect both devices to the same trusted Wi-Fi. Enable **Music → … → Keep AirPlay and Cast on** once per tablet. This setting applies to all profiles. A silent foreground-service notification lets you turn both off. Both listeners start on Wi-Fi or Ethernet and resume at app launch or after reboot. Force-stop, manufacturer battery controls, network isolation or a port conflict can prevent receiving.

- Check receiver status in Music. Start a stream on the sender. Music shows playback without switching screens. Pause or stop Cast from Music. Disconnect AirPlay from its sender. Use **View full screen** for video and **Minimise** to return.
- With background receiving off, use the one-off buttons below. No root, notification listener access or separate receiver install is needed for direct receiving.

- **AirPlay → Start AirPlay here** starts [AirPlayer](https://github.com/seancheung/airplayer). One-off and background sessions accept connections without a password. Anyone who can reach the receiver can start streaming. Use trusted Wi-Fi only.
- **AirPlay music** works through the audio output menu in your music app. Select **Home Centre** there. When the sender provides track information, Music, Focus wall, the receiver screen and the background notification show the title and artist. The album cover fills the card background behind the header. Home Centre reads these fields directly from AirPlay without Android playback access. Disconnecting clears the in-memory title, artist and cover.
- **AirPlay controls** become available when Home Centre finds the current sender’s DACP service on your network. Use previous, play/pause and next on the card. Seek from the sending app. The timeline shows the duration when the sender supplies it.
- **Screen Mirroring** is available from Control Centre on iPhone, iPad or Mac. It can send H.264 video and sound without song details. For titles and artists try the music app's audio output menu instead. Direct HLS and photo playback are disabled.
- **Bluetooth speaker mode** requires Android's A2DP Sink profile. On the Lenovo TB710FU tested with Android 17, the Bluetooth service reported A2DP Source enabled and A2DP Sink disabled. Home Centre cannot enable that system profile. Pairing the tablet to a Bluetooth speaker sends tablet audio out.
- **Google Cast → Start Cast here** runs [OpenChromecast](https://github.com/yukarikaname/openchromecast) on port 8009. From a compatible sender, choose Home Centre and send a public HTTPS media link such as an MP4. The tablet fetches the link itself. Anyone who can reach the receiver may send links while it is open. Keep it on a trusted network without port forwarding. This is an experimental media receiver. Android screen mirroring, browser tab mirroring, stock YouTube, Google Home and protected content are unsupported.
- In one-off mode tap video to reveal **Stop receiving** or use Android Back. In background mode turn off the shared switch to shut down both receivers. Multicast discovery can be blocked by guest Wi-Fi, client isolation or emulator networking. Close other Cast receivers if the port is busy.
- **DLNA casting** uses [LeanCast](https://github.com/addozhang/leancast/releases/latest). Open **Music → … → Open LeanCast · DLNA**. With LeanCast running on the same trusted Wi-Fi, open a video in the Bilibili phone app, tap **TV / 投屏** and select **LeanCast**. Keep LeanCast visible for video. Anyone on the network may control it. Stop it in LeanCast.
- **Apple Music on Android** uses [Google Cast](https://support.apple.com/en-us/101645). LeanCast receives DLNA, and Home Centre's experimental OpenChromecast receiver does not support Apple Music. To use that phone picker, choose a compatible Google Cast device.
- **Other receiver apps** retains shortcuts for standalone AirPlayer and [AirScreen](https://play.google.com/store/apps/details?id=com.ionitech.airscreen). Stop those sessions inside the corresponding app. Home Centre's playback controls can operate an external receiver when it publishes a media session and playback access is enabled.

The interface bundles IBM Plex Sans for controls, text and digits, and IBM Plex Serif for headings. See [third-party source and licence notes](THIRD_PARTY.md) before sharing a build.

## Lyrics

Triple-tap Media on the wall for the record player. The current cover supplies the label and background colours. Playback spins the label and moves the tonearm. The player keeps the current source’s transport controls. Android sessions need playback access. AirPlay can supply track data directly. Some streams lack a title, artist or reliable timing.

**Music → … → Online lyrics** is off by default for each profile. When enabled, Home Centre sends the title and artist to [LRCLIB](https://lrclib.net/docs) and compares durations locally. Ten automatic results are cached in memory and cleared on profile change or disabling online lyrics. Tap the lyric preview or the lyrics icon in the full-screen player. Timed lines follow playback. Tap a line in the lyrics dialog to seek if supported.

Choose **Save lyrics offline** to keep a match. **Find another version** lets you edit the title and artist, search LRCLIB, then **Import** a timed or plain version. The full-screen player uses imported text first, even with online lookup off. **Remove offline copy** deletes it. Removing the profile also deletes its imports.

[Dux Shell typography](https://github.com/duxlabs-dev/dux-shell/blob/9b8399966ab3a56125fc1da1e0175c5fb624e738/quickshell/Modules/Settings/ThemeFontsTab.qml) and its [lyrics controller](https://github.com/duxlabs-dev/dux-shell/blob/9b8399966ab3a56125fc1da1e0175c5fb624e738/quickshell/Services/LyricsController.qml) informed the settings and playback behaviour.

## Phone remote

On trusted private Wi-Fi, tap the QR button and start a 10-minute session. Scan the QR with a phone on the same LAN. On NFC-equipped tablets you may write the temporary URL to an empty writable NDEF tag. It expires with the session. Keep Home Centre visible. Stop sharing from the QR button, switch profiles, or leave the app.

The built-in HTTP server listens on the active Wi-Fi IPv4 address. It uses a random per-session code in the URL fragment. Requests require that code, a matching host and a same-origin browser request. **HTTP is unencrypted.** Anyone with the code or access to the network traffic could operate the remote. Use it only on a trusted LAN and never forward its port. The remote can send playback commands, submit text for review, and request toggling one light explicitly chosen on the tablet. It cannot read saved notes, service credentials, chat responses or the home device list. Sending a link never opens it automatically. Some routers isolate wireless clients, which blocks pairing.

## Code map

- [HomeSurface](app/src/main/java/dev/homecentre/HomeSurface.kt) hosts the dashboard. [CardEditor](app/src/main/java/dev/homecentre/CardEditor.kt) handles layout changes and [ActivityCards](app/src/main/java/dev/homecentre/ActivityCards.kt) selects live content.
- [FocusLayout](app/src/main/java/dev/homecentre/FocusLayout.kt) maps grid coordinates to the profile’s widgets, limits flick travel and calculates shared tile edges. [FocusWall](app/src/main/java/dev/homecentre/FocusWall.kt) renders only nearby cells and recentres after settling. Repeated previews use the same widget state.
- [Marketplace](app/src/main/java/dev/homecentre/Marketplace.kt) manages [plugin definitions](plugins/README.md). [Stock](app/src/main/java/dev/homecentre/Stock.kt) and [StockPage](app/src/main/java/dev/homecentre/StockPage.kt) implement inventory and its controls.
- [CastingService](app/src/main/java/dev/homecentre/CastingService.kt) runs the background receivers. [MediaWidget](app/src/main/java/dev/homecentre/MediaWidget.kt) exposes status and playback controls.
- [AirPlayTrack](app/src/main/java/dev/homecentre/AirPlayTrack.kt) reads incoming metadata. [AirPlayRemote](app/src/main/java/dev/homecentre/AirPlayRemote.kt) handles sender controls and [VinylPlayer](app/src/main/java/dev/homecentre/VinylPlayer.kt) draws the full-screen player.
- [RecipeDiscovery](app/src/main/java/dev/homecentre/RecipeDiscovery.kt) and [RecipeChat](app/src/main/java/dev/homecentre/RecipeChat.kt) handle search and recipe suggestions. [RecipeFiles](app/src/main/java/dev/homecentre/RecipeFiles.kt) and [RecipePdf](app/src/main/java/dev/homecentre/RecipePdf.kt) extract local files for [CookingView](app/src/main/java/dev/homecentre/CookingView.kt).

## Extension points

- [FaceCamera.kt](app/src/main/java/dev/homecentre/FaceCamera.kt) binds CameraX for manual scans and the opt-in [automatic switcher](app/src/main/java/dev/homecentre/AutomaticFaceSwitch.kt). [FaceEngine.kt](app/src/main/java/dev/homecentre/FaceEngine.kt) detects, aligns and embeds faces on the device. [FaceMatching.kt](app/src/main/java/dev/homecentre/FaceMatching.kt) scores templates and rejects uncertain results. [Recognition.kt](app/src/main/java/dev/homecentre/Recognition.kt) supplies the manual confirmation freshness check.

- [Household.kt](app/src/main/java/dev/homecentre/Household.kt) defines ProfilePort and AccountPort. Local profiles use stable IDs. The account slot is scoped by profile and provider. Replacing a binding updates one provider. Account records are encrypted by AES-GCM with an Android Keystore key. Profile removal clears its records. Revoke tokens at the service separately. MUSIC reserves an account slot for a future authorised music provider. No Apple ID passwords are requested.
- [Services.kt](app/src/main/java/dev/homecentre/Services.kt) defines HomePort and AgentPort. This build uses [Home Assistant REST](https://developers.home-assistant.io/docs/api/rest/) and Chat Completions. History is limited to the most recent eight complete exchanges within 24,000 characters. Recipe imports send standalone requests when you enable the agent.
- [Tablet.kt](app/src/main/java/dev/homecentre/Tablet.kt) handles local playback and timers. [Phone.kt](app/src/main/java/dev/homecentre/Phone.kt) and [phone.html](app/src/main/assets/phone.html) implement the temporary local remote.
- Hardware motion and permanent remote access require separate work. This version assumes the manual two-link arm.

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

### Emulator checks

The 0.12 tablet build passed **92 JVM tests**. Eight targeted emulator checks passed, including full-screen animation in both directions, cooking progress across the transition, wall navigation and phone remote recreation. Four checks for keyboard, ingredient and Bilibili navigation also failed with the original transition on the same emulator.

For the wall tests, launch **Device Manager → Home Centre Mosaic** (`Home_Centre_Mosaic`, Android 16, 1920 × 1280 at 260 dpi). With only the test emulator connected, run the following from this folder.

```powershell
.\gradlew.bat connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=dev.homecentre.FocusWallTest"
```

For profile checks, run `ProfileFlowTest` and `FaceRecognitionTest` on a test emulator. They exercise manual switching, the offline models, rotated frames, multiple faces, encrypted storage and deletion. To include the live cancellation test, use an emulator with an emulated front camera, an unenrolled profile and camera permission enabled. Pass the instrumentation argument `emulatedCamera=true`. Test recognition with consenting household members in typical lighting on the intended tablet, including a first run in airplane mode.

Networking on the emulator is virtualised. Test phone pairing, NFC and audio hardware on a physical device.

Run instrumented tests on an isolated emulator with background receiving off and no running timer. Tests briefly advertise on the network. On physical hardware, enable both receivers, reboot and unlock, confirm discovery from a phone and test pairing and screen-off playback. Direct ADB forwarding cannot verify phone discovery.

### Physical tablet checks

On 31 December 2026 the Lenovo TB710FU received an in-place update to the 0.12 (12) development build. Its installed APK matched the tested APK with SHA-256 `f8a6753aa7a15c951b448b8c8582cd243aa382080cf330b95ed3ec3cc19c9605`.

Live provider requests from a linked profile, household face matching and real cookbook imports still need hands-on verification. To check sharing, link a second profile to a dedicated test account, make one request, then stop sharing and verify that the second profile returns to its previous connection.

Check speaker quality, charging under load, brightness, keep-awake behaviour and Apple Music controls on the tablet. Try a multi-page cookbook and a photographed recipe, then verify that returning from full screen preserves the current step and ingredient checks. Test optional integrations with a non-critical light and a dedicated test agent.
