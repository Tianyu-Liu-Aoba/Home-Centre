package dev.homecentre

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
            val start = media.fetchSemanticsNode().boundsInRoot.width
            onNodeWithContentDescription("Resize Media").performClick()
            onNodeWithText("Large").performClick()
            check(media.fetchSemanticsNode().boundsInRoot.width > start*1.15f)
            media.tripleTap()
            open(TileId.MEDIA)
            onNodeWithContentDescription("AirPlay").assertIsDisplayed()
            capture("full-media")
            exit.performClick()
            onNodeWithContentDescription("Focus Clock").performTouchInput { click() }
            waitUntil(5000) { clock.isDisplayed() }
            onNodeWithContentDescription("Resize Clock").performClick()
            onNodeWithText("Small").performClick()
            val clockBounds = clock.fetchSemanticsNode().boundsInRoot
            check(media.fetchSemanticsNode().boundsInRoot.width > clockBounds.width*1.35f)
            capture("sizes")
            val saved = h.storage.value(member,"wall")
            clock.tripleTap()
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

    @Test fun fullScreenWidgetsHaveTheirOwnControls(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Expanded widgets")
        val timer = h.timer
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.layout = TileId.entries.fold(h.layout) { grid,id -> if (id.optional) grid.withTile(id,true) else grid }
                h.timer = Countdown(899000L)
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
            runOnIdle { h.timer = timer; h.switchTo(original); h.storage.remove(member.id) }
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
            onNodeWithContentDescription("Back in Recipes & notes").performClick()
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
            val calendar = onNodeWithContentDescription("Move Calendar & weather")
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
        val timer = h.timer
        val preview = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("preview") == "true"
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.timer = Countdown(899000L)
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
                h.timer = Countdown(900000L,end = h.now + 842000L)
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
            runOnIdle { h.timer = timer; h.switchTo(original); h.storage.remove(member.id) }
        }
    }
}
