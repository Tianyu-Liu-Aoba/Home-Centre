# Home Centre Ideas

*Project brief · 10 December 2026*

**Latest update** · [[Home Centre Progress|Android 0.11, screenshots, scrolling demo and hardware checklist]] · 29 December 2026

Home Centre is a customizable tabletop smart-home console with a near-square touchscreen on a **manual two-link arm**. It should be useful for home controls and everyday tasks such as showing a recipe or running a timer, with music and casting available alongside them. The display should be easy to reposition by hand and steady while being tapped.

## Decisions and design ideas

- **Decided** · Use a manual two-link arm for the first version. No hardware has been bought. The build order is **choose hardware → estimate and measure the moving mass → design the mechanism**.
- **From the sketches** · Aim for an 8–10 inch high-density capacitive touchscreen. Prefer a square or near-square face, with grips on both sides, a hinged screen mount, and a low, rounded base with a rotating top. The base is intended to house compute, audio, and power distribution.
- **Expandable software** · The first prototype targets a second-hand Android tablet running a native Kotlin and Material 3 Expressive dashboard. The phone remote runs in a browser. An optional Linux host can run agents, an AirPlay receiver or future hardware services. Keep home controls independent of music playback.
- **Apple Music** · Start with the official app on the Android tablet. Check sign-in, background playback, recovery after reboot, separate Android users, lossless output and Dolby Atmos on the chosen hardware. [Waydroid](https://waydro.id/) on a Pi remains an unverified Linux experiment. [Apple lossless guidance](https://support.apple.com/en-us/118295) · [Apple Atmos guidance](https://support.apple.com/en-gb/109354)
- **Phone and network** · The tablet hosts a temporary phone remote on trusted Wi-Fi, opened by QR code or NFC. It supports playback, incoming text for review and one selected light. The app also includes AirPlay and experimental Cast receivers. Bluetooth guest audio, private remote access via Tailscale and these Linux receiver options remain ideas for later. Try [Shairport Sync](https://github.com/mikebrady/shairport-sync) for AirPlay audio and metadata, and [UxPlay](https://github.com/FDH2/UxPlay) for screen mirroring. Explore [FCast](https://fcast.org/) for open casting. Google Cast compatibility depends on the sender and receiver.
- **Future ideas** · Motorized swivel or preset poses, a built-in or USB camera for following a person, and optional household recognition. The sketches also explore hydraulic or gas assistance for holding positions and a rotary electrical connection for the base. Decide these after the manual arm proves useful.

## Android prototype

The [Android project](../HomeCentreAndroid/README.md) supports Android 9 and up. Start on stock firmware. Try the on-device timer, recipes, shared links, playback controls, volume and brightness before connecting services. Settings includes optional Home Assistant and agent connections over HTTPS. The temporary phone remote uses a QR code or a blank writable NFC tag on supported tablets. Use it on trusted Wi-Fi only.

Home Centre profiles keep separate notes, preferences and service connections. Any person at the tablet can switch them. Use separate Android users for private app sessions where the manufacturer supports them. See [[Home Centre Progress#Connections and privacy|Connections and privacy]] for shared features and receiver limitations.

### Widget layout and local profiles

The dashboard starts with four glass cards. Long-press to rearrange, resize, add or pin cards. Choose one clock per profile. Swipe right for Smart devices or left for Apps. Open Control centre for the timer, settings and plugin marketplace, including Household stock. Import an .ics file or subscribe to an HTTPS or webcal calendar for updates while the dashboard is open.

Enable **Music → … → Keep AirPlay and Cast on** for background receiving. The built-in AirPlayer receiver handles screen mirroring with audio. OpenChromecast handles compatible public HTTPS media links. AirScreen remains an external shortcut. Test discovery and pairing on the household network.

**Profiles → Face recognition** supports manual scans and optional automatic switching. Fast mode keeps the front camera on while the dashboard is active. Enrolment and matching run on the tablet. Voice recognition for profiles remains a future idea.

![[Attachments/Home Centre Sketches/05 - Widget layout.jpg|640]]

### Focus wall

The new sketch keeps up to four opaque square tiles in the centre. The surrounding tiles are darker and more translucent. The player gives album art most of the space, with transport controls down the side, progress underneath and the source at the lower right.

The Android prototype has a **Focus wall** switch in Appearance. The Folia-inspired wall uses the widgets and plugins added to the current profile’s dashboard. Drag the wall continuously in any direction and release to bring a widget into focus. Smaller, dimmer previews repeat beyond the edges and share the same widget data. The + button adds a widget to both views. Large summaries put the remaining time, next appointment or current track ahead of the tile name. The playback controls use matching icon sizes. Tap to add a tile, double-tap to focus on it alone, or hold and drag to swap positions. Each profile keeps its own selection and can return to the previous grid.

![[Attachments/Home Centre Sketches/06 - Focus wall.jpg|640]]

## First hardware shortlist

The **used Xiaomi Pad 6 Pro** and the **used OPPO Pad 2 at about £100** can both be evaluated on Android. Both combine the display, touch, compute, and speakers. Bootloader status matters for the optional native Linux desktop. The smaller HDMI display and a separate Linux host remain the modular option. No hardware has been bought.

| Path | Price and hardware | Fit for Home Centre |
| --- | --- | --- |
| **Used Xiaomi Pad 6 Pro** | **Price pending.** Look for 23046RP50C / liuqin, an 11-inch 490 g tablet with Snapdragon 8+ Gen 1. | Native ARM64 Fedora/GNOME port and a documented HyperOS dual-boot option. Prioritize an already-unlocked unit and confirm exact firmware. See the Linux shortlist below. [Xiaomi specifications](https://www.mi.com/xiaomi-pad-6-pro/specs) · [Fedora beta](https://github.com/psych2090707/liuqin-fedora/releases/tag/v0.2.0-beta.1) |
| **Used OPPO Pad 2** | **About £100**, user-found offer. OPPO lists about 552 g and 258.03 × 189.39 × 6.54 mm. The 11.61-inch 2800 × 2000 display is 7:5 at about 296 ppi. | Run Apple Music and the native Android dashboard on one device. OPPO advertises Dolby Atmos and documents multiple user profiles on the Japanese model. Verify those features on the listing's ColorOS build. Wi-Fi carries data and the moving arm needs a charging lead. [OPPO specifications](https://www.oppo.com/en/accessories/oppo-pad-2/specs/) · [Audio features](https://www.oppo.com/en/accessories/oppo-pad-2/) · [OPPO Pad 2 user guide](https://www.oppojapan.com/guidebook/oppopad2.pdf#page=13) |
| **Raspberry Pi 5, 4 GB** | **£105.60** board. The listed £11.50 supply and £4.80 active cooler bring the subtotal to **£121.90** before storage, shipping and the separate display. | Compact Linux option with built-in Wi-Fi and straightforward hardware expansion. The earlier browser dashboard proposal, receiver services and Waydroid would need separate evaluation. [Board](https://thepihut.com/products/raspberry-pi-5?variant=42531604922563) · [Supply](https://thepihut.com/collections/raspberry-pi/products/raspberry-pi-27w-usb-c-power-supply) · [Cooler](https://thepihut.com/products/active-cooler-for-raspberry-pi-5?src=raspberrypi) |
| **Used Dell Wyse 5070** | **About £73** in one UK listing for the J4105, 8 GB RAM, 32 GB SSD and power adapter. Budget for a DisplayPort-to-HDMI adapter and check whether Wi-Fi is fitted. | Lower-cost x86 Linux host that can also sit elsewhere on the network while the OPPO is on the arm. Prefer a larger SSD for a combined Linux desktop and Waydroid install. If driving the Waveshare directly, check that the adapter passes the display's native mode. [Example listing](https://www.ebay.co.uk/itm/206686578831) · [Dell specifications](https://www.delltechnologies.com/asset/en-ai/products/thin-clients/technical-support/Wyse_5070_executive_summary_and_data_sheet.pdf#page=5) |

UK listing prices checked on 10 December 2026. The tablet price is the user's lead and the listing has not been inspected.

**Tablet checks before choosing** · Confirm the model and installed ColorOS region. Verify the official Apple Music app can be installed, sign in and play a track on that unit. Test switching between two Android profiles if separate libraries are important. Check the screen edges, USB-C charging, battery condition, and whether the seller can remove their accounts and reset the unit. Confirm the tablet feels comfortable to reach and reposition in landscape.

### Separate Raspberry Pi-Based Linux display setup

| Component | Proposed part | Reason |
| --- | --- | --- |
| Display | **Waveshare 8inch 1536x2048 LCD, SKU 23740** | 8-inch IPS capacitive touch, 4:3 in landscape, about 320 ppi. The manufacturer lists an assembly mass of 311 g and an overall envelope of 190 × 128 × 11 mm. It takes HDMI video and USB touch. [Manufacturer specifications](https://docs.waveshare.net/8inch_1536x2048_LCD/) · [Product listing](https://www.waveshare.com/product/8inch-1536x2048-lcd.htm) |
| Compute | **Raspberry Pi 5, 4 GB** or a **used x86 host** | Size the stationary base after selecting the host. Use 64-bit Raspberry Pi OS Desktop on the Pi. The 8 GB Pi remains an option if measurements show a need for more RAM. [Pi 5](https://www.raspberrypi.com/products/raspberry-pi-5/) · [Raspberry Pi OS](https://www.raspberrypi.com/software/operating-systems/) |
| Bench accessories | Official Pi Active Cooler, official Pi 27 W USB-C supply, 64 GB microSD, micro-HDMI-to-HDMI path, USB touch cable, and a separate 5 V USB supply for the display | Confirm which leads and adapters the display kit includes. Separate power on the bench keeps display testing independent of the Pi’s USB power budget. The display documentation lists about 4 W, and the Pi supply’s rating is its capacity. [Cooling and power guidance](https://www.raspberrypi.com/documentation/computers/raspberry-pi.html) · [Display connections](https://docs.waveshare.net/8inch_1536x2048_LCD/) |
| Initial audio | Display’s built-in speaker for bench checks | Select the base speaker, amplifier or DAC after testing a working playback path and deciding how much sound the base should produce. [Display hardware](https://docs.waveshare.net/8inch_1536x2048_LCD/) |

**Fallback display** · Waveshare 8inch 768x1024 LCD, SKU 27026, preserves the 8-inch 4:3 shape at 160 ppi. Its product listing reports 426 g without identifying the weighed contents. Confirm the bare assembly mass before using it in the arm budget. [Fallback product listing](https://www.waveshare.com/8inch-768x1024-LCD.htm)

## Moving-mass estimate

The **display head** is everything carried at the screen end of the arm. The tablet path carries its compute, battery, and speakers in the head. The separate-display path puts the host, main power supply, and eventual base audio hardware below the arm.

| Display-head component | Xiaomi Pad 6 Pro | OPPO Pad 2 | Waveshare 23740 | Basis |
| --- | ---: | ---: | ---: | --- |
| Tablet or display assembly | 490 g | 552 g | 311 g | Manufacturer specification |
| Cradle and rear mounting plate | 80–150 g | 80–150 g | 80–150 g | Early design allowance |
| Two grips | 30–70 g | 30–70 g | 30–70 g | Early design allowance, combined |
| Fasteners and cable supported by the head | 20–40 g | 20–40 g | 20–40 g | Early design allowance |
| **Estimated assembled head** | **620–750 g** | **682–812 g** | **441–571 g** | Sum of the rows above |

Use a **0.80 kg** dummy head for the Xiaomi Pad 6 Pro, **0.85 kg** for the OPPO Pad 2, or **0.60 kg** for the Waveshare, with representative dimensions and balance. The allowance for each cradle is provisional. The two links, shoulder and elbow hardware, and the part of the harness carried along the arm add their own loads. Record those masses and their positions when sizing the shoulder and base.

## Torque hinges and grips

Use the maximum **horizontal** distance from each joint axis to the centre of mass of every part it carries. Gravitational torque is the sum of mass × 9.81 × horizontal distance in metres. Check the most demanding pose across the joint's travel. The following offsets illustrate how to compare listings. The link geometry and tap force are still provisional.

| Joint | Example head offset | Gravity torque from 0.85 kg head alone | Adjustable torque range to compare, per complete axis |
| --- | ---: | ---: | ---: |
| Display tilt | 20 mm | 0.17 N·m | 0.5–1.0 N·m |
| Elbow | 120 mm | 1.00 N·m | 1.5–2.5 N·m |
| Shoulder | 220 mm | 1.83 N·m | 2.5–4.0 N·m |

A 5 N test push with a 100 mm perpendicular lever arm adds 0.50 N·m at the joint. Include link, joint and cable mass in the gravity calculation. Look for free-stop friction hinges with torque specified in both directions, tolerance and cycle life, start and running effort, travel, radial and axial load ratings, and mounting dimensions. Ask whether torque is per hinge or per pair. Two 1 N·m hinges on the same axis provide about 2 N·m nominally. For a vertical-axis base swivel, select drag and side-load capacity by testing touch stability and hand effort. [Southco position-control hinges](https://southco.com/en_us_int/hinges/positioning-hinges/e6-st-constant-torque-position-control-hinges)

For the grips, compare rounded two-screw pull handles with about 90–120 mm usable length and 25–35 mm clear finger depth as mock-up dimensions. Check mounting-hole spacing, fastener access, grip mass, and clearance at the USB-C plug, speaker grilles, controls, and pivots. Bolt both grips into the removable cradle, use soft pads and positive edge retention for the tablet, and test one-handed pulling and twisting with the dummy head. If a shoulder hinge that holds position takes too much force to move, shorten the reach or try a counterbalance. [Counterbalanced hinges](https://media.southco.com/media/static/Literature/cb-cb.en.pdf)

## OPPO Pad 2 bootloader and Linux desktop

- **OPD2201** · There is an unofficial unlock lead. PLPatcher's community compatibility list reports support for the Dimensity 9000 Pad 2 via GeekFlashTool. ROM乐园 also describes unlocking this model to install another Android firmware. The seller's exact ColorOS build has not been verified. [Community compatibility list](https://github.com/LF-Repo/PLPatcher#supported-devices) · [ROM乐园 report](https://www.romleyuan.com/lec/pageSearch?name=OPPO&pageNum=11)
- **OPD2202** · A commercial servicing tool lists this model, but I found no confirmed bootloader unlock tied to a specific retail firmware build. Ask for the model number and full ColorOS build from About device before making unlockability part of the purchase decision. [Servicing tool release](https://www.martview-forum.com/threads/pandora-tool-ultra-10-3-45-update.199949/)
- **Native Linux** · I found no public bootable desktop Linux port for either OPPO Pad 2 model. The OnePlus Pad 4 project does document native Arch Linux ARM and KDE Plasma on the Qualcomm-based OPD2514, with a device-specific kernel and boot chain. [OnePlus Pad 4 Linux project](https://github.com/mzakamin-hub/iceland-mainline)
- **Desktop without replacing ColorOS** · Run an XFCE session in Termux:X11 with a Linux userland for local experiments, or use the tablet as a remote desktop client for a Linux machine that runs the agents. The second option keeps jobs running independently of the tablet, and Android still runs Apple Music. [Termux:X11](https://github.com/termux/termux-x11) · [PRoot-Distro](https://github.com/termux/proot-distro)

## Used tablets to compare for native Linux

Prioritize a documented port for the exact tablet model and firmware. Charging, touch, Wi-Fi, speakers, and suspend matter for the console. Check the front camera separately if people tracking becomes a priority.

| Tablet to search for | Why it is on the shortlist |
| --- | --- |
| **Xiaomi Pad 6 Pro · 23046RP50C · liuqin** | The Fedora Remix v0.2.0-beta.1 maintainer reports working display, touch, Wi-Fi, four speakers, and both cameras on their 512 GB CSOT unit with HyperOS base firmware OS3.0.7.0.VMYCNXM. The release documents touchscreen dual boot between Fedora and HyperOS. It requires an unlocked bootloader, and a complete fresh install and recovery on a second stock unit had yet to be verified at release. Check charging, sleep, cameras, and Android playback on the unit we buy. [Fedora release notes](https://github.com/psych2090707/liuqin-fedora/releases/tag/v0.2.0-beta.1) |
| **Xiaomi Pad 6 · 23043RP34G · pipa** | 11-inch alternative with a separate Fedora port. The tablet weighs 490 g. The port reports touch, Wi-Fi, speakers, mic, charging and sleep. The front camera is unsupported in that build. [Xiaomi specifications](https://www.mi.com/global/product/xiaomi-pad-6/specs/) · [Fedora port and status](https://github.com/rr1111/pipa-fedora-builder-43) |
| **Xiaomi Pad 5 · 21051182G · nabu** | Budget Snapdragon option if substantially cheaper than the Pad 6. Native Ubuntu and Arch-based images exist. Charging, audio and suspend support should be checked against the exact image. [Ubuntu port](https://github.com/Kumar-Jy/xiaomi-nabu-ubuntu) · [Arch-based port](https://github.com/FisiFla/nabu-cachyos) |
| **Lenovo Legion Tab Gen 5 / Y700 Gen 5 · TB323FU** | Compact 8.8-inch, about 360 g. The community port reports charging, touchscreen, Wi-Fi and audio working. Check Android firmware compatibility and the release's suspend notes. [Lenovo specifications](https://psref.lenovo.com/Detail/LenovoTablets/Legion_Tab_8_8_5?M=ZAH20064TH) · [Linux port and hardware status](https://github.com/joonhoekim/tb323fu-linux) |
| **OnePlus Pad 4 · OPD2514 · iceland** | Native Arch Linux ARM with KDE Plasma. At 13.2 inches it is the large-screen option and would need a new arm payload estimate. [OnePlus specifications](https://www.oneplus.com/global/pad-4) · [Linux port](https://github.com/mzakamin-hub/iceland-mainline) |
| **Microsoft Surface Go 2 · Intel Core m3-8100Y · 8 GB / 128 GB SSD** | The conventional x86-64 desktop Linux option. It is 10.5 inches and the Wi-Fi model weighs 544 g. The Linux Surface project lists working touch, Wi-Fi, speakers and suspend. [Microsoft specifications](https://support.microsoft.com/en-us/surface/models/surface-go-2-specs-and-features) · [Linux Surface feature matrix](https://github.com/linux-surface/linux-surface/wiki/Supported-Devices-and-Features) |

For a used Xiaomi running HyperOS, ask for the model number, full firmware build, and proof of bootloader state. The Pad 6 Pro was a China-market model, and Xiaomi excludes mainland-China devices from its global unlock program. [Xiaomi launch information](https://c.mi.com/global/post/587730) · [Xiaomi bootloader FAQ](https://www.mi.com/global/support/faq/details/KA-07238/)

The Intel Surface Go 2 stays x86-64. It can develop or access the same browser dashboard and remote agent services as an ARM64 tablet. For services that run locally on both machines, keep source and configuration in Git, rebuild dependencies for each CPU, and verify ARM64 support for native agent binaries, libraries, and container images. Test one complete agent workflow on real ARM64 hardware early. [Docker multi-platform builds](https://docs.docker.com/build/building/multi-platform/)

## Build order

1. **Validate the hardware path.** On the tablet, test Apple Music, the Android dashboard in landscape, and charging while in use. On a Linux host with a separate display, test native resolution, landscape touch rotation, cold boot, power and audio. For either, record port positions, plug clearance, and mount dimensions before laying out the cradle.
2. **Weigh the complete head.** Weigh the chosen tablet or display and record the balance point with the cradle, grips, fasteners, and supported cable fitted. Use the corresponding dummy head to compare reach and grip positions before the enclosure is finished.
3. **Design the two-link arm and base around measured loads.** Mock up useful viewing heights and maximum reach at full scale. Size the tilt, elbow, and shoulder joints using mass and distance from each axis. Check holding, touch wobble, sliding, and tipping at maximum extension in the least stable swivel position. The sketch’s roughly 2× panel-weight base and its provisional power estimate are starting ideas. Base footprint, ballast, and final power capacity come from the measurements.

## Original sketches

### Display and manual two-link arm

![[Attachments/Home Centre Sketches/01 - Display and two-link arm.jpg|640]]

### Hardware and software ideas

![[Attachments/Home Centre Sketches/02 - Hardware and software ideas.jpg|640]]

### Rotary base power

![[Attachments/Home Centre Sketches/03 - Rotary power sketch.jpg|640]]

### Phone and network connections

![[Attachments/Home Centre Sketches/04 - Phone and network ideas.jpg|640]]
