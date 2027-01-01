package dev.homecentre

import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class FocusWallTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun SemanticsNodeInteraction.tripleTap() = performTouchInput {
        click(center)
        advanceEventTime(85)
        click(center)
        advanceEventTime(85)
        click(center)
    }

    private fun capture(name: String) {
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("preview") != "true") return
        compose.waitForIdle()
        // Wait for the app's draw to reach the window even on a software-rendered emulator.
        // screencap below reads the displayed surface directly. A separate
        // PixelCopy here can time out on software-rendered test devices.
        android.os.SystemClock.sleep(if (name == "playing") 2000 else 700)
        val ui = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("screencap -p /data/local/tmp/hc-$name.png")).use { it.readBytes() }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun playbackAndOfflineLyrics(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Listening")
        val song = SongKey("Night Ferry","Harbour Lights",225)
        val lines = LyricSheet(listOf(Cue(0,"…"),Cue(40000,"Every window holds a star"),
            Cue(90000,"On the water, silver lines"),Cue(130000,"And the shoreline slips away"),
            Cue(175000,"We can see the other side")))
        val ui = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        val session = android.media.session.MediaSession(activity,"Silent UI test")
        val offline = LyricFile(h.storage,member,song)
        val art = wallpaperBitmap(activity.contentResolver,"sunset",640,640)
        fun state(playing: Boolean,pos: Long) {
            session.setPlaybackState(android.media.session.PlaybackState.Builder()
                .setActions(android.media.session.PlaybackState.ACTION_PLAY_PAUSE or
                    android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT or
                    android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    android.media.session.PlaybackState.ACTION_SEEK_TO)
                .setState(if (playing) android.media.session.PlaybackState.STATE_PLAYING
                    else android.media.session.PlaybackState.STATE_PAUSED,pos,if (playing) 1f else 0f).build())
        }
        ui.adoptShellPermissionIdentity("android.permission.MEDIA_CONTENT_CONTROL")
        try {
            runOnIdle {
                session.setMetadata(android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE,song.title)
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST,song.artist)
                    .putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART,art)
                    .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION,song.seconds*1000).build())
                session.isActive = true
                state(true,60000)
                h.storage.save(member)
                h.switchTo(member.id)
                h.lyrics = true
                h.lyricCache.put(song,lines)
                h.useFocusMode(true)
                h.tick()
            }
            waitUntil(5000) { onNodeWithContentDescription("Pause").isDisplayed() }
            val control = onNodeWithContentDescription("Pause").fetchSemanticsNode().boundsInRoot
            val card = onNodeWithTag("focused-MEDIA").fetchSemanticsNode().boundsInRoot
            check(control.width <= card.width * .21f && control.height <= card.height * .16f)
            val cover = onNodeWithContentDescription("Album art")
            val originalCover = cover.fetchSemanticsNode().boundsInRoot
            onNodeWithContentDescription("Actions for Media").performClick()
            onNodeWithText("Extra large").performClick()
            val largerCover = cover.fetchSemanticsNode().boundsInRoot
            check(largerCover.width > originalCover.width * 1.15f)
            check(kotlin.math.abs(largerCover.width - largerCover.height) <= 1f)
            check(onNodeWithContentDescription("Pause").fetchSemanticsNode().boundsInRoot.size == control.size)
            capture("compact-music")
            onNodeWithContentDescription("Open Media full screen").performClick()
            waitUntil(5000) { onNodeWithText(lines.cues[1].text).isDisplayed() }
            onNodeWithTag("record").assertIsDisplayed()
            onNodeWithContentDescription("Pause").assertIsDisplayed()
            onNodeWithTag("media-timeline").assertIsDisplayed()
            capture("playing")
            val seek = java.util.concurrent.atomic.AtomicLong(-1)
            runOnIdle { session.setCallback(object: android.media.session.MediaSession.Callback() {
                override fun onSeekTo(pos: Long) { seek.set(pos) }
            }) }
            onNodeWithContentDescription("Seek").performTouchInput { click(center) }
            waitUntil(5000) { seek.get() in 110000L..115000L }
            onNodeWithContentDescription("Lyrics").performClick()
            onNodeWithText("Save lyrics offline").performClick()
            waitUntil(5000) { onNodeWithText("Remove offline copy").isDisplayed() }
            check(offline.read() == lines.copy(saved = true))
            runOnIdle {
                h.sheet = null
                h.lyrics = false
                h.lyricCache.evictAll()
                state(false,100000)
                h.tick()
            }
            waitUntil(5000) { onNodeWithContentDescription("Play").isDisplayed() && onNodeWithText(lines.cues[2].text).isDisplayed() }
            onNodeWithText(lines.cues[1].text).assertDoesNotExist()
            onNodeWithContentDescription("Lyrics").performClick()
            onNodeWithText("Remove offline copy").performClick()
            waitUntil(5000) { offline.read() == null }
            runOnIdle {
                h.sheet = null
                session.setMetadata(android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE,"New title").build())
            }
            waitUntil(5000) { onNodeWithText("New title").isDisplayed() }
            onNodeWithContentDescription("Album art").assertDoesNotExist()
            onNodeWithTag("stage-lyrics").assertDoesNotExist()
        } finally {
            ui.dropShellPermissionIdentity()
            session.release()
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun fullScreenTransitionTracksTheTileAndItsButton(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Tile transition")
        val tile = onNodeWithTag("focused-MEDIA")
        val screen = onNodeWithTag("fullscreen-MEDIA")
        val expand = onNodeWithContentDescription("Open Media full screen")
        val exit = onNodeWithContentDescription("Exit full screen")
        fun bounds(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot
        try {
            runOnIdle { h.storage.save(member); h.switchTo(member.id); h.useFocusMode(true) }
            val tileBounds = bounds(tile)
            val expandCenter = bounds(expand).center
            val wallBounds = bounds(onNodeWithTag("wall-grid"))
            mainClock.autoAdvance = false

            expand.performClick()
            mainClock.advanceTimeBy(64)
            val growing = bounds(screen)
            val movingButton = bounds(exit).center
            check(growing.width in tileBounds.width..<wallBounds.width)
            check(growing.height in tileBounds.height..<wallBounds.height)
            onNodeWithContentDescription("Wall menu").assertDoesNotExist()

            mainClock.advanceTimeBy(400)
            val fullButton = bounds(exit).center
            check(bounds(screen) == wallBounds)
            check((movingButton - expandCenter).getDistance() < (fullButton - expandCenter).getDistance())

            runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
            mainClock.advanceTimeBy(144)
            val shrinking = bounds(screen)
            check(shrinking.width in tileBounds.width..<wallBounds.width)
            check(shrinking.height in tileBounds.height..<wallBounds.height)
            check((bounds(exit).center - expandCenter).getDistance() < (fullButton - expandCenter).getDistance())

            mainClock.advanceTimeBy(320)
            screen.assertDoesNotExist()
            check(bounds(tile) == tileBounds)
            check(bounds(expand).center == expandCenter)
            onNodeWithContentDescription("Wall menu").assertIsDisplayed()
        } finally {
            mainClock.autoAdvance = true
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun resizeAndTripleTapPreserveTheWall(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Full screen test")
        val media = onNodeWithTag("focused-MEDIA")
        val clock = onNodeWithTag("focused-CLOCK")
        val exit = onNodeWithContentDescription("Exit full screen")
        fun open(id: TileId) {
            onNodeWithTag("fullscreen-${id.name}").assertIsDisplayed()
            onNodeWithContentDescription("Wall menu").assertDoesNotExist()
            exit.assertIsDisplayed()
        }
        try {
            runOnIdle { h.storage.save(member); h.switchTo(member.id); h.useFocusMode(true) }
            val originalBounds = media.fetchSemanticsNode().boundsInRoot
            val start = originalBounds.width
            val fullScreen = onNodeWithContentDescription("Open Media full screen")
            val initialControl = fullScreen.fetchSemanticsNode().boundsInRoot.size
            val trackName = onNode(hasAnyAncestor(hasTestTag("focused-MEDIA")) and hasText("Media"),useUnmergedTree = true)
            fun titleGlyphHeight(): Float {
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                trackName.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) {
                    check(it(layouts))
                }
                return layouts.single().getBoundingBox(0).height
            }
            val initialGlyphHeight = titleGlyphHeight()
            onNodeWithContentDescription("Resize Media").assertDoesNotExist()
            val wall = onNodeWithTag("wall-grid")
            val origin = wall.fetchSemanticsNode().boundsInRoot.topLeft
            wall.performTouchInput {
                val outside = originalBounds.bottomRight - origin + androidx.compose.ui.geometry.Offset(6f,6f)
                val travel = start * .11f
                swipe(outside,outside + androidx.compose.ui.geometry.Offset(travel,travel),durationMillis = 400)
            }
            val resizedWidth = media.fetchSemanticsNode().boundsInRoot.width
            check(resizedWidth > start*1.15f)
            onNodeWithTag("Resize Media from top left").performTouchInput {
                val travel = start * .075f
                swipe(topLeft + androidx.compose.ui.geometry.Offset(6f,6f),
                    topLeft + androidx.compose.ui.geometry.Offset(6f-travel,6f-travel),durationMillis = 400)
            }
            check(media.fetchSemanticsNode().boundsInRoot.width > resizedWidth * 1.06f)
            check(fullScreen.fetchSemanticsNode().boundsInRoot.size == initialControl)
            runOnIdle {
                val saved = FocusLayout.restore(h.storage.value(member,"wall"),h.layout)
                check(saved.scaleOf(TileId.MEDIA) > 1.15f)
            }
            check(titleGlyphHeight() == initialGlyphHeight)
            media.tripleTap()
            open(TileId.MEDIA)
            capture("full-media")
            exit.performClick()
            onNodeWithContentDescription("Focus Clock").performTouchInput { click() }
            waitUntil(5000) { clock.isDisplayed() }
            onNodeWithContentDescription("Actions for Clock").performClick()
            onNodeWithText("Small").performClick()
            val clockBounds = clock.fetchSemanticsNode().boundsInRoot
            check(media.fetchSemanticsNode().boundsInRoot.width > clockBounds.width*1.35f)
            capture("sizes")
            val saved = h.storage.value(member,"wall")
            fun zoom(from: Float, to: Float) {
                clock.performTouchInput {
                    val start = androidx.compose.ui.geometry.Offset(width * from,0f)
                    val finish = androidx.compose.ui.geometry.Offset(width * to,0f)
                    down(0,center - start)
                    down(1,center + start)
                    advanceEventTime(45)
                    updatePointerTo(0,center - finish)
                    updatePointerTo(1,center + finish)
                    move()
                    up(1)
                    up(0)
                }
            }
            zoom(.29f,.13f)
            clock.assertIsDisplayed()
            zoom(.13f,.29f)
            open(TileId.CLOCK)
            runOnIdle { check(!h.analogue) }
            capture("full-clock")
            runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
            media.assertIsDisplayed()
            clock.assertIsDisplayed()
            onNodeWithContentDescription("Focus Calendar & weather").tripleTap()
            open(TileId.AGENDA)
            onNodeWithContentDescription("Manage calendars").assertIsDisplayed()
            onNodeWithText("Choose city").assertIsDisplayed()
            capture("full-calendar")
            exit.performClick()
            check(saved == h.storage.value(member,"wall"))
            runOnIdle { h.switchTo(original) }
            runOnIdle { h.switchTo(member.id) }
            check(clock.fetchSemanticsNode().boundsInRoot.width == clockBounds.width)
            onNodeWithContentDescription("Open Clock full screen").performClick()
            open(TileId.CLOCK)
            exit.performClick()
            runOnIdle { check(h.layout == CardLayout()) }
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun removeAndRestoreATileAndOpenAgentChat(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member
        val member = Member(UUID.randomUUID().toString(),"Tile actions")
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.saveLayout(h.layout.withTile(TileId.AGENT,true))
                h.useFocusMode(true)
            }
            onNodeWithContentDescription("Actions for Media").performClick()
            onNodeWithText("Remove Media").performClick()
            onNodeWithTag("focused-MEDIA").assertDoesNotExist()
            runOnIdle {
                val saved = CardLayout.read(h.storage.value(member,"cards"))
                check(TileId.MEDIA !in saved.order)
                h.switchTo(original.id)
                h.switchTo(member.id)
            }
            onNodeWithContentDescription("Add tile").performClick()
            onNodeWithText("Media").performClick()
            runOnIdle { check(TileId.MEDIA in h.layout.order) }

            onNodeWithContentDescription("Focus Agent").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitUntil(5000) { onNodeWithTag("focused-AGENT").isDisplayed() }
            onNodeWithText("Open chat").assertIsDisplayed().performClick()
            onNodeWithTag("fullscreen-AGENT").assertIsDisplayed()
            onNodeWithTag("agent-chat").assertIsDisplayed()
            onNodeWithText("Connect agent").assertIsDisplayed()
            runOnIdle {
                h.storage.bind(member,Provider.AGENT,Account("https://example.invalid","test"))
                h.agentRevision++
            }
            onNodeWithTag("chat-transcript").assertIsDisplayed()
            onNodeWithText("Message").performTextInput("Draft question")
            onNodeWithContentDescription("Send").assertIsEnabled()
            runOnIdle { check(h.prompt == "Draft question") }
        } finally {
            runOnIdle {
                h.switchTo(original.id)
                h.storage.remove(member.id)
            }
        }
    }

    @Test fun analogueClockAndStandaloneWeather(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Clock and weather")
        val clock = onNodeWithTag("focused-CLOCK")
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.analogue = true
                h.storage.value(member,"wall",FocusLayout.restore("",h.layout).select(TileId.CLOCK,true).encode())
                h.useFocusMode(true)
            }
            val local = localTime(h.now)
            val day = local.format(java.time.format.DateTimeFormatter.ofPattern("EEEE"))
            val date = local.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy"))
            val withinClock = hasAnyAncestor(hasTestTag("focused-CLOCK"))
            onNode(withinClock and hasText(day),useUnmergedTree = true).assertIsDisplayed()
            onNode(withinClock and hasText(date),useUnmergedTree = true).assertIsDisplayed()
            onNode(withinClock and hasText("Clock"),useUnmergedTree = true).assertDoesNotExist()
            capture("analogue-clock")
            clock.performTouchInput { click() }
            waitUntil(5000) { onNodeWithText("Switch to digital").isDisplayed() }
            onNodeWithText("Open Clock full screen").performClick()
            onNodeWithTag("fullscreen-CLOCK").assertIsDisplayed()
            onNodeWithContentDescription("Exit full screen").performClick()

            onNodeWithContentDescription("Add tile").performClick()
            onNodeWithText("Weather").performClick()
            runOnIdle { check(TileId.WEATHER in CardLayout.read(h.storage.value(member,"cards")).order) }
            onNodeWithContentDescription("Focus Weather").performTouchInput { doubleClick() }
            waitUntil(5000) { onNodeWithTag("focused-WEATHER").isDisplayed() }
            capture("weather-tile")
            onNodeWithText("Choose city").performClick()
            onNodeWithTag("card-WEATHER").assertIsDisplayed()
            onNodeWithText("City or postcode").assertIsDisplayed()
            onNodeWithContentDescription("Actions for Weather").performClick()
            onNodeWithText("Back in Weather").performClick()
            onNodeWithContentDescription("Open Weather full screen").performClick()
            onNodeWithTag("fullscreen-WEATHER").assertIsDisplayed()
            onNodeWithText("Weather by Open-Meteo").assertIsDisplayed()
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun finishedTimerRingsOnTheAlarmStreamAndCanBeSilenced(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(), "Timer alarm")
        val saved = h.clock.read()
        val audio = activity.getSystemService(AudioManager::class.java)
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.layout = h.layout.withTile(TileId.TIMER, true)
                h.storage.value(member, "wall", FocusLayout(h.layout.order, listOf(TileId.TIMER)).encode())
                h.clock.set(TimerBoard())
                h.timers = h.clock.read()
                h.useFocusMode(true)
                h.startTimer(1500L)
            }
            val stop = onNodeWithContentDescription("Stop alarm for Timer 1")
            waitUntil(15000) { stop.isDisplayed() }
            SystemClock.sleep(5500)
            stop.assertIsDisplayed()
            check(audio.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM })
            stop.performClick()
            onNodeWithContentDescription("Repeat Timer 1").assertIsDisplayed()
            runOnIdle { check(h.timers.entries.size == 1 && TimerAlarmService.ringing.isEmpty()) }
        } finally {
            runOnIdle {
                h.clock.set(saved)
                h.timers = saved
                h.switchTo(original)
                h.storage.remove(member.id)
            }
        }
    }

    @Test fun homeAppIsDiscoverableAndHomeIntentReturnsToDashboard(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        check(activity.packageManager.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.name == MainActivity::class.java.name })
        try {
            runOnIdle { h.tab = Tab.SETTINGS }
            onNodeWithText("Default home app").performScrollTo().assertIsDisplayed()
            runOnIdle { activity.startActivity(home.setClass(activity, MainActivity::class.java)) }
            waitUntil(10000) { onNodeWithText("Default home app").isNotDisplayed() }
            runOnIdle { check(h.tab == Tab.HOME && h.homeRequest > 0) }
        } finally {
            runOnIdle { h.tab = Tab.HOME }
        }
    }

    @Test fun timerTileRunsAndManagesSeveralCountdowns(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(), "Multiple timers")
        val saved = h.clock.read()
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.layout = h.layout.withTile(TileId.TIMER, true)
                h.storage.value(member, "wall", FocusLayout(h.layout.order, listOf(TileId.TIMER)).encode())
                h.clock.set(TimerBoard())
                h.timers = h.clock.read()
                h.useFocusMode(true)
            }
            val tile = hasAnyAncestor(hasTestTag("focused-TIMER"))
            val title = onNode(tile and hasText("Timer"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val handle = onNodeWithTag("Resize Timer from top left").fetchSemanticsNode().boundsInRoot
            check(title.left - handle.left >= 36 * activity.resources.displayMetrics.density)
            onNode(tile and hasText("Start")).performScrollTo().performClick()
            onNode(tile and hasText("Add timer")).performClick()
            val picker = hasAnyAncestor(hasTestTag("card-TIMER"))
            onNode(picker and hasText("1m")).performScrollTo().performClick()
            onNode(picker and hasText("Start")).performScrollTo().performClick()
            onNodeWithTag("card-TIMER").assertDoesNotExist()
            onNode(tile and hasContentDescription("Pause Timer 1")).performClick()
            onNode(tile and hasContentDescription("Resume Timer 1")).assertIsDisplayed()
            onNode(tile and hasContentDescription("Pause Timer 2")).assertIsDisplayed()
            runOnIdle {
                val (first, second) = h.clock.read().entries
                check(first.countdown.duration == 300000L && first.countdown.end == 0L)
                check(second.countdown.duration == 60000L && second.countdown.running(h.now))
                check(h.sheet == null)
                h.timers = h.timers.copy(entries = listOf(
                    first.copy(countdown = first.countdown.copy(left = 225000L)),
                    second.copy(countdown = second.countdown.copy(end = h.now + 45000L))
                ))
                h.clock.set(h.timers)
            }
            onNode(tile and hasContentDescription("Elapsed time for Timer 1")).assert(
                SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(.25f, 0f..1f))
            )
            capture("timer-wall")
            onNodeWithContentDescription("Open Timer full screen").performClick()
            val full = hasAnyAncestor(hasTestTag("fullscreen-TIMER"))
            onNode(full and hasContentDescription("Resume Timer 1")).performClick()
            onNode(full and hasContentDescription("Remove Timer 1")).performClick()
            onNode(full and hasContentDescription("Pause Timer 2")).assertIsDisplayed()
            runOnIdle { check(h.clock.read().entries.single().label == "Timer 2") }
        } finally {
            runOnIdle {
                h.clock.set(saved)
                h.timers = saved
                h.switchTo(original)
                h.storage.remove(member.id)
            }
        }
    }

    @Test fun fullScreenWidgetsHaveTheirOwnControls(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Expanded widgets")
        val timers = h.timers
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.layout = TileId.entries.fold(h.layout) { grid,id -> if (id.optional) grid.withTile(id,true) else grid }
                h.timers = TimerBoard(899000L)
                h.useFocusMode(true)
            }
            val checks = listOf(TileId.TIMER to "Set time",TileId.SAVED to "Add item",TileId.AGENT to "Connect agent",
                TileId.DEVICES to "Connect Home Assistant", TileId.NOTICES to "Open settings to enable notification summaries.")
            for ((id,label) in checks) {
                onNodeWithContentDescription("Focus ${id.title}").tripleTap()
                onNodeWithTag("fullscreen-${id.name}").assertIsDisplayed()
                onNodeWithText(label).assertIsDisplayed()
                if (id == TileId.TIMER) {
                    onNodeWithTag("fullscreen-countdown").assertTextEquals("14:59")
                    capture("full-timer")
                    onNodeWithText("Set time").performClick()
                    runOnIdle { check(h.sheet == Sheet.TIMER); h.sheet = null }
                }
                onNodeWithContentDescription("Exit full screen").performClick()
                onNodeWithTag("focused-MEDIA").assertIsDisplayed()
            }
        } finally {
            runOnIdle { h.timers = timers; h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun fullScreenPluginsAndActivity(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Plugins")
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                for (name in listOf("hydrate","stock")) {
                    val plugin = PluginFormat.parse(readPlugin(activity.assets.open("plugins/homecentre.$name.json")))
                    h.layout = h.plugins.install(plugin,h.layout,true)
                }
                h.layout = h.layout.copy(live = LiveCard.TIMER)
                h.useFocusMode(true)
            }
            val exit = onNodeWithContentDescription("Exit full screen")
            onNodeWithContentDescription("Focus Water tracker").tripleTap()
            onNodeWithContentDescription("Increase Glasses of water").performClick()
            onNodeWithText("1 / 8").assertIsDisplayed()
            exit.performClick()
            onNodeWithContentDescription("Focus Household stock").tripleTap()
            onNodeWithText("Add item").assertIsDisplayed()
            exit.performClick()
            onNodeWithContentDescription("Focus Activity").tripleTap()
            onNodeWithTag("fullscreen-countdown").assertIsDisplayed()
            exit.performClick()
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun cardActionsAndStepIngredients(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Cards")
        val soup = Recipe("番茄汤",listOf("清水 500毫升","盐 少许","番茄 两个","葱花 少许"),
            listOf("番茄切块，加入清水。","煮开后，加盐调味。"),uses = listOf(listOf(2,0),listOf(1,0)))
        fun row(id: Int) = onNodeWithTag("ingredient-$id")
        fun checkOrder(first: Int,second: Int) {
            val a = row(first).fetchSemanticsNode().boundsInRoot
            val b = row(second).fetchSemanticsNode().boundsInRoot
            check(a.bottom < b.top)
        }
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.layout = h.layout.withTile(TileId.SAVED,true).withTile(TileId.TIMER,true)
                h.storeClips(listOf(Clip(soup.name,"",recipe = soup)))
                h.storage.value(member,"wall",FocusLayout(h.layout.order,listOf(TileId.SAVED,TileId.TIMER)).encode())
                h.useFocusMode(true)
            }
            onNodeWithText("Set time").performClick()
            onNodeWithTag("card-TIMER").assertIsDisplayed()
            onNodeWithText("Find recipes").performClick()
            onNodeWithTag("card-FIND").assertIsDisplayed()
            onNodeWithText("Search sites").performClick()
            val query = onNodeWithText("Dish or ingredients")
            query.performTouchInput { click() }
            query.performTextInput("apple crumble")
            waitUntil(10000) { onNodeWithContentDescription("Hide keyboard").isDisplayed() }
            onNodeWithContentDescription("Hide keyboard").performClick()
            waitUntil(10000) { onNodeWithTag("card-TIMER").isDisplayed() }
            onNodeWithTag("card-TIMER").assertIsDisplayed()
            runOnIdle { check(h.sheet == null && h.tab == Tab.HOME) }
            capture("cards")
            onNodeWithContentDescription("Actions for Recipes & notes").performClick()
            onNodeWithText("Back in Recipes & notes").performClick()
            onNodeWithContentDescription("Cook 番茄汤").performClick()
            onNodeWithTag("recipe-step").assertTextEquals("Step 1 of 2")
            onNodeWithText("Ingredients").performClick()
            checkOrder(0,2)
            row(0).performClick()
            onNodeWithContentDescription("Open Recipes & notes full screen").performClick()
            row(0).assertIsOn()
            checkOrder(0,2)
            checkOrder(2,1)
            capture("ingredients")
            onNodeWithText("Next").performClick()
            onNodeWithTag("recipe-step").assertTextEquals("Step 2 of 2")
            checkOrder(0,1)
            checkOrder(1,2)
            row(0).assertIsOn()
            onNodeWithContentDescription("Exit full screen").performClick()
            onNodeWithText("Return to step 2").performClick()
            onNodeWithTag("recipe-step").assertTextEquals("Step 2 of 2")
            onNodeWithTag("card-TIMER").assertIsDisplayed()
            capture("card-cook")
            onNodeWithText("Finish").performClick()
            onNodeWithTag("card-COOK").assertDoesNotExist()
            runOnIdle { check(h.sheet == null && h.tab == Tab.HOME && h.cookingCards == 0) }
            onNodeWithText("Import recipe").performClick()
            onNodeWithText("HTTPS recipe link or recipe text").performTextInput("黄瓜片\n用料\n黄瓜 1根\n做法\n黄瓜切片。")
            onNodeWithText("Save and cook").performScrollTo().performClick()
            waitUntil(5000) { onNodeWithText("黄瓜切片。").isDisplayed() }
            onNodeWithTag("card-TIMER").assertIsDisplayed()
            runOnIdle { check(h.sheet == null && h.storage.clips(member).first().recipe?.name == "黄瓜片") }
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun cookingViewSavesAndReopens(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Cooking")
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.layout = h.layout.withTile(TileId.SAVED,true)
                h.useFocusMode(true)
            }
            onNodeWithContentDescription("Focus Recipes & notes").tripleTap()
            onNodeWithText("Import recipe").performClick()
            onNodeWithText("HTTPS recipe link or recipe text").performTextInput(
                "Apple & oat crumble\nIngredients\n4 apples, sliced\n80 g rolled oats\n60 g flour\n50 g butter\n1 tsp cinnamon\nMethod\nHeat the oven to 180°C. Spread the apples in a baking dish.\nRub the butter into the flour. Stir in the oats and cinnamon.\nScatter over the fruit and bake for 35 minutes.")
            onNodeWithText("Save and cook").performClick()
            waitUntil(5000) { onNodeWithTag("cooking").isDisplayed() }
            onNodeWithText("4 apples, sliced").performClick()
            onNodeWithText("Next").performClick()
            onNodeWithContentDescription("Larger instructions").performClick()
            onNodeWithTag("recipe-step").assertTextEquals("Step 2 of 3")
            capture("recipe")
            onNodeWithContentDescription("Close cooking view").performClick()
            onNodeWithText("Start cooking").performClick()
            onNodeWithTag("recipe-step").assertTextEquals("Step 1 of 3")
            runOnIdle { check(h.storage.clips(member).single().recipe?.steps?.size == 3) }
            runOnIdle {
                val long = Recipe("Long step",listOf("Apples"),listOf("Slice the apples. ".repeat(32),"Serve."))
                h.selection = h.selection!!.copy(recipe = long)
            }
            onNodeWithText("More").performClick()
            onNodeWithTag("recipe-step").assertTextEquals("Step 1 of 2")
            onNodeWithText("Back").assertIsEnabled().performClick()
            onNodeWithText("Back").assertIsNotEnabled()
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun defaultWallCommitsShortAndRepeatedSwipes(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Swipe test")
        try {
            runOnIdle { h.storage.save(member); h.switchTo(member.id); h.useFocusMode(true) }
            val wall = onNodeWithTag("wall-grid")
            val bounds = wall.fetchSemanticsNode().boundsInRoot
            val pitch = bounds.minDimension*.215f
            fun swipeBy(x: Float,y: Float,duration: Long) {
                wall.performTouchInput {
                    val delta = androidx.compose.ui.geometry.Offset(x*pitch,y*pitch)
                    swipe(center-delta/2f,center+delta/2f,duration)
                }
                waitForIdle()
            }
            fun assertFocus(id: TileId) {
                onNodeWithTag("focused-${id.name}").assertIsDisplayed()
                runOnIdle { check(FocusLayout.restore(h.storage.value(member,"wall"),h.layout).focused == listOf(id)) }
            }
            swipeBy(-.43f,0f,320)
            assertFocus(TileId.LIVE)
            swipeBy(0f,-2f,520)
            assertFocus(TileId.AGENDA)
            swipeBy(0f,1f,100)
            assertFocus(TileId.LIVE)
            swipeBy(1f,0f,170)
            assertFocus(TileId.MEDIA)
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun focusReorderAndRestore(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Wall test")
        fun focused() = FocusLayout.restore(h.storage.value(member,"wall"),h.layout).focused
        try {
            runOnIdle { h.storage.save(member); h.switchTo(member.id) }
            onNodeWithContentDescription("Focus wall").performClick()
            onNodeWithTag("focused-MEDIA").assertIsDisplayed()
            onNodeWithContentDescription("Focus Clock").performTouchInput { click() }
            waitUntil(5000) { focused().size == 2 }
            onNodeWithTag("focused-CLOCK").assertIsDisplayed()
            onNodeWithContentDescription("Focus Calendar & weather").performTouchInput { doubleClick() }
            waitUntil(5000) { focused() == listOf(TileId.AGENDA) }
            val src = onNodeWithContentDescription("Focus Clock")
            val dst = onNodeWithContentDescription("Focus Media")
            val delta = dst.fetchSemanticsNode().boundsInRoot.center - src.fetchSemanticsNode().boundsInRoot.center
            src.performTouchInput {
                down(center)
                advanceEventTime(850L)
                moveBy(delta / 2f)
                moveBy(delta / 2f)
                up()
            }
            waitUntil(5000) { FocusLayout.restore(h.storage.value(member,"wall"),h.layout).previews.first() == TileId.MEDIA }
            // Drag the focused tile onto Media, then put the calendar back alone.
            val calendar = onNodeWithContentDescription("Actions for Calendar & weather")
            val into = dst.fetchSemanticsNode().boundsInRoot.center - calendar.fetchSemanticsNode().boundsInRoot.center
            calendar.performTouchInput {
                down(center)
                advanceEventTime(850L)
                moveBy(into)
                up()
            }
            waitUntil(5000) { focused() == listOf(TileId.MEDIA) }
            onNodeWithContentDescription("Focus Calendar & weather").performTouchInput { doubleClick() }
            waitUntil(5000) { focused() == listOf(TileId.AGENDA) }
            runOnIdle { h.switchTo(original); h.switchTo(member.id) }
            onNodeWithTag("focused-AGENDA").assertIsDisplayed()
            onNodeWithContentDescription("Apps").performClick()
            waitUntil(5000) { onNodeWithContentDescription("Search apps").isDisplayed() }
            onNodeWithContentDescription("Widgets").performClick()
            waitUntil(5000) { onNodeWithContentDescription("Return to grid").isDisplayed() }
            onNodeWithContentDescription("Return to grid").performClick()
            onNodeWithContentDescription("Edit Clock").assertIsDisplayed()
            runOnIdle { check(h.layout == CardLayout()) }
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }

    @Test fun panAndTimerSummary(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Board test")
        val timers = h.timers
        val preview = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("preview") == "true"
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.timers = TimerBoard(899000L)
                h.useFocusMode(true)
            }
            val board = onNodeWithTag("wall-grid")
            val player = onNodeWithTag("focused-MEDIA")
            onNodeWithContentDescription("Focus Timer").assertDoesNotExist()
            onNodeWithContentDescription("Focus Agent").assertDoesNotExist()
            onNodeWithContentDescription("Add tile").performClick()
            onNodeWithText("Timer").performClick()
            val countdown = onNodeWithTag("summary-TIMER",useUnmergedTree = true)
            countdown.assertTextEquals("14:59").assertIsDisplayed()
            check(countdown.fetchSemanticsNode().boundsInRoot.height > 50f)
            val originalBounds = player.fetchSemanticsNode().boundsInRoot
            val previewBounds = onNodeWithContentDescription("Focus Timer").fetchSemanticsNode().boundsInRoot
            check(previewBounds.width * previewBounds.height < originalBounds.width * originalBounds.height * .55f)
            check(originalBounds.width < board.fetchSemanticsNode().boundsInRoot.width * .4f)
            runOnIdle {
                h.timers = TimerBoard().start(842000L,h.now)
            }
            onNodeWithText("Remaining").assertIsDisplayed()
            capture("wall")
            // Two cell widths to the right, then two up. A matching reverse
            // gesture must restore the same centre and neighbours.
            val pitch = minOf(board.fetchSemanticsNode().boundsInRoot.width,board.fetchSemanticsNode().boundsInRoot.height)*.215f
            fun pan(x: Int,y: Int) {
                board.performTouchInput {
                    val delta = androidx.compose.ui.geometry.Offset(x*pitch,y*pitch)
                    swipe(center-delta/2f,center+delta/2f,1100)
                }
                waitForIdle()
            }
            pan(2,0)
            waitForIdle()
            onNodeWithTag("focused-CLOCK").assertIsDisplayed()
            onNodeWithContentDescription("Focus Media").assertIsDisplayed()
            pan(0,-2)
            waitForIdle()
            onNodeWithTag("focused-TIMER").assertIsDisplayed()
            pan(-2,2)
            player.assertIsDisplayed()
            pan(3,0)
            onNodeWithTag("focused-TIMER").assertIsDisplayed()
            pan(3,0)
            onNodeWithTag("focused-AGENDA").assertIsDisplayed()
            onNodeWithContentDescription("Focus Media").performTouchInput { doubleClick() }
            waitUntil(5000) { player.isDisplayed() }
            player.assertIsDisplayed()
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            countdown.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(results) }
            check(!results.single().hasVisualOverflow)
            runOnIdle { check(h.layout == CardLayout().withTile(TileId.TIMER,true)) }
            if (preview) {
                runOnIdle { h.layout = TileId.entries.fold(h.layout) { grid,tile -> if (tile.optional) grid.withTile(tile,true) else grid } }
                capture("dense")
                onNodeWithContentDescription("Focus Timer").performTouchInput { doubleClick() }
                waitUntil(5000) { onNodeWithTag("focused-TIMER").isDisplayed() }
                capture("timer-focus")
                onNodeWithContentDescription("Focus Calendar & weather").performTouchInput { click() }
                onNodeWithContentDescription("Focus Clock").performTouchInput { click() }
                onNodeWithContentDescription("Focus Media").performTouchInput { click() }
                waitUntil(5000) { FocusLayout.restore(h.storage.value(member,"wall"),h.layout).focused.size == 4 }
                capture("four")
            }
        } finally {
            runOnIdle { h.timers = timers; h.switchTo(original); h.storage.remove(member.id) }
        }
    }
}
