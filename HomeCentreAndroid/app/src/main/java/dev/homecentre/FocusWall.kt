package dev.homecentre

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.animateSizeAsState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.format.DateTimeFormatter

internal val focusTileCornerRadius = 14.dp

@Composable private fun TilePicker(expanded: Boolean, dismiss: () -> Unit) {
    val h = hub
    val available = (TileId.entries + h.plugins.installed.map { it.tile }).filterNot { it in h.layout.order }
    DropdownMenu(expanded,dismiss) {
        available.forEach { id ->
            DropdownMenuItem({ Text(h.tileTitle(id)) }, {
                h.saveLayout(h.layout.withTile(id,true))
                dismiss()
            },leadingIcon = { Icon(icons.Add,null) })
        }
        DropdownMenuItem({ Text("Plugin marketplace") }, { dismiss(); h.tab = Tab.MARKET },
            leadingIcon = { Icon(icons.Extension,null) })
    }
}

@Composable internal fun BoxScope.WallControls(motion: TileFullScreenMotion?, go: (Int) -> Unit) {
    val h = hub
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    @Composable fun Control(icon: ImageVector, name: String, action: () -> Unit) {
        IconButton(action,Modifier.size(46.dp).background(ink.copy(.82f),CircleShape)
            .border(1.dp,frost.copy(.16f),CircleShape)) {
            Icon(icon,name,Modifier.size(22.dp),tint = frost)
        }
    }
    fun Modifier.slide(x: Float,y: Float) = graphicsLayer {
        val progress = motion?.progress ?: 0f
        alpha = 1f - progress
        translationX = x.dp.toPx() * progress
        translationY = y.dp.toPx() * progress
    }.then(if (motion != null) Modifier.clearAndSetSemantics {} else Modifier)
    val end = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    Row(Modifier.align(Alignment.TopStart).slide(-18f * end,-24f).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Control(icons.GridView,"Return to grid") { h.useFocusMode(false) }
        FaceCameraStatus()
    }
    Row(Modifier.align(Alignment.TopEnd).slide(18f * end,-24f).padding(12.dp),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            Control(icons.Add,"Add tile") { adding = true }
            TilePicker(adding) { adding = false }
        }
        Box {
            Control(icons.MoreHoriz,"Wall menu") { menu = true }
            DropdownMenu(menu,{ menu = false }) {
                @Composable fun Option(icon: ImageVector, name: String, action: () -> Unit) {
                    DropdownMenuItem({ Text(name) },{ menu = false; action() }, leadingIcon = { Icon(icon,null) })
                }
                Option(icons.Settings,"Settings") { h.tab = Tab.SETTINGS }
                Option(icons.Palette,"Appearance") { h.sheet = Sheet.STYLE }
                Option(icons.AccountCircle,"Profiles") { h.sheet = Sheet.PEOPLE }
                Option(icons.QrCode2,"Phone remote") { h.sheet = Sheet.PAIR }
                Option(icons.Tune,"Control centre") { h.tab = Tab.DEVICES }
            }
        }
    }
    Box(Modifier.align(Alignment.BottomStart).slide(-18f * end,24f).padding(12.dp)) {
        Control(Icons.AutoMirrored.Rounded.ArrowBack,"Smart devices") { go(0) }
    }
    Box(Modifier.align(Alignment.BottomEnd).slide(18f * end,24f).padding(12.dp)) {
        Control(Icons.AutoMirrored.Rounded.ArrowForward,"Apps") { go(2) }
    }
}

@Composable private fun rememberFullScreenSource(id: TileId, preferred: MutableMap<TileId,TileFullScreenSource>?)
    : TileFullScreenSource {
    val source = remember(id) { TileFullScreenSource() }
    DisposableEffect(id,preferred,source) {
        preferred?.set(id,source)
        onDispose { if (preferred?.get(id) === source) preferred.remove(id) }
    }
    return source
}

private class WallDrag {
    val bounds = mutableMapOf<Any,Pair<TileId,LayoutCoordinates>>()
    var tile by mutableStateOf<TileId?>(null)
    var point by mutableStateOf(Offset.Zero)
    var target by mutableStateOf<TileId?>(null)
    fun move(next: Offset) {
        point = next
        target = bounds.values.firstOrNull { (id,node) ->
            id != tile && node.isAttached && node.boundsInRoot().contains(next)
        }?.first
    }
    fun clear() { tile = null; target = null }
}

@Composable private fun Modifier.wallTarget(tile: TileId, drag: WallDrag): Modifier {
    val token = remember(tile) { Any() }
    DisposableEffect(token) { onDispose { drag.bounds.remove(token) } }
    return onGloballyPositioned { drag.bounds[token] = tile to it }
}

@Composable private fun Modifier.wallGestures(tile: TileId, layout: FocusLayout,
    save: (FocusLayout) -> Unit, expand: () -> Unit, onSolo: () -> Unit): Modifier {
    val h = hub
    val name = h.tileTitle(tile)
    fun tap() {
        if (layout.focused.size == 4) h.tell("Four tiles in focus. Unfocus one or double-tap to focus just this tile.")
        else save(layout.select(tile))
    }
    return semantics(mergeDescendants = true) {
        contentDescription = "Focus $name"
        onClick { tap(); true }
        customActions = listOf(
            CustomAccessibilityAction("Focus only $name") { onSolo(); true },
            CustomAccessibilityAction("Open $name full screen") { expand(); true })
    }.wallTaps({ tap() },onSolo,expand)
}

@Composable private fun Modifier.wallDrag(tile: TileId, drag: WallDrag, layout: FocusLayout,
    save: (FocusLayout) -> Unit, resizeTargets: WallResizeTargets): Modifier {
    val haptic = LocalHapticFeedback.current
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { coordinates = it }.pointerInput(tile,layout) {
        try {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    if (resizeTargets.grabbed == null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        drag.tile = tile
                        coordinates?.let { node -> drag.move(node.localToRoot(it)) }
                    }
                },
                onDragCancel = drag::clear,
                onDragEnd = {
                    val target = drag.target
                    drag.clear()
                    if (target != null) save(layout.swap(tile,target))
                }
            ) { change, _ ->
                if (drag.tile == tile) {
                    change.consume()
                    coordinates?.let { node -> drag.move(node.localToRoot(change.position)) }
                }
            }
        } finally {
            if (drag.tile == tile) drag.clear()
        }
    }
}

private class WallViewport {
    var anchor by mutableStateOf(IntOffset.Zero)
    var position by mutableStateOf(Offset.Zero)
    var target by mutableStateOf<IntOffset?>(IntOffset.Zero)
    var zoom by mutableFloatStateOf(1f)
    var motion: Job? = null

    suspend fun collapse() {
        if (zoom == 0f) return
        animate(zoom,0f,animationSpec = spring(dampingRatio = .84f,stiffness = 1050f)) { value,_ ->
            zoom = value.coerceAtLeast(0f)
        }
    }
}

// Measure each card once at its natural size. A pan only translates layers.
// During a spring the card can change aspect, while its contents scale uniformly.
@Stable
private class PreviewFrame(cell: IntOffset, geometry: WallGeometry, stage: State<Size>,
    private val viewport: WallViewport) {
    private val bounds = geometry.bounds(cell)
    private val expanded by derivedStateOf {
        geometry.expanded(cell,stage.value.width,stage.value.height)
    }
    private val resizes = geometry.inBlock(cell)
    private val pitch = geometry.pitch
    val width = (bounds.width*pitch-4f).dp
    val height = (bounds.height*pitch-4f).dp
    private val sx get() = if (resizes) 1f+(expanded.width-bounds.width)*pitch/width.value*viewport.zoom else 1f
    private val sy get() = if (resizes) 1f+(expanded.height-bounds.height)*pitch/height.value*viewport.zoom else 1f

    fun place(widthPx: Int,heightPx: Int) = Modifier.graphicsLayer {
        val zoom = if (resizes) viewport.zoom else 0f
        clip = true
        transformOrigin = TransformOrigin(0f,0f)
        translationX = ((bounds.left+(expanded.left-bounds.left)*zoom)*pitch+2f)*density + widthPx/2f
        translationY = ((bounds.top+(expanded.top-bounds.top)*zoom)*pitch+2f)*density + heightPx/2f
        scaleX = sx
        scaleY = sy
    }.size(width,height)

    fun content(origin: TransformOrigin,limit: Float = 1f,crop: Boolean = false): Modifier {
        if (!resizes) return Modifier
        return Modifier.graphicsLayer {
            val x = sx
            val y = sy
            val uniform = if (crop) maxOf(x,y) else minOf(x,y,limit)
            transformOrigin = origin
            scaleX = uniform/x
            scaleY = uniform/y
        }
    }
}

@Composable private fun FocusSizeOptions(id: TileId, layout: FocusLayout, resize: (FocusSize) -> Unit) {
    FocusSize.entries.forEach { size ->
        val current = layout.scaleOf(id) == size.scale
        DropdownMenuItem({ Text(size.label) }, { resize(size) },
            modifier = Modifier.semantics { selected = current },
            trailingIcon = { if (current) Icon(icons.Check,null) })
    }
}

@Stable
internal class WallCardBody(val actions: CardActions) {
    private var owner by mutableStateOf<Any?>(null)

    @Composable fun Content(close: (() -> Unit)? = null, home: @Composable () -> Unit = {}) {
        val host = remember { Any() }
        // The previous host saves the page state when it leaves composition.
        // Wait for that before mounting the same page in the new host.
        if (owner != null && owner !== host) return
        CardBody(actions,close,home)
        DisposableEffect(host) {
            owner = host
            onDispose { if (owner === host) owner = null }
        }
    }
}

@Composable private fun FocusedWidget(id: TileId, tile: Modifier, layout: FocusLayout, typing: Boolean,
    source: TileFullScreenSource, save: (FocusLayout) -> Unit, expand: () -> Unit, body: WallCardBody?,
    content: @Composable (TileId) -> Unit) {
    val h = hub
    val focus = LocalFocusManager.current
    var actionsOpen by remember { mutableStateOf(false) }
    val name = h.tileTitle(id)
    val nav = cardActions
    val page = nav.current
    val canUnfocus = layout.focused.size > 1
    val showActions = { actionsOpen = true }
    val solo = { save(layout.select(id, true)) }
    val surfaceActions = Modifier.semantics {
        contentDescription = "Actions for $name"
        onClick { showActions(); true }
        customActions = listOf(
            CustomAccessibilityAction("Focus only $name") { solo(); true },
            CustomAccessibilityAction("Open $name full screen") { expand(); true })
    }

    @Composable fun FullScreenAndActions(modifier: Modifier = Modifier) {
        Box(modifier) {
            IconButton(expand,Modifier.onGloballyPositioned { source.button = it }) {
                Icon(icons.Fullscreen,"Open $name full screen",tint = sky)
            }
            DropdownMenu(actionsOpen,{ actionsOpen = false }) {
                if (page != null) DropdownMenuItem({ Text("Back in $name") }, {
                    actionsOpen = false
                    nav.back()
                },leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack,null) })
                if (id == TileId.MEDIA && page == null) DropdownMenuItem({ Text("Playback settings") }, {
                    actionsOpen = false
                    nav.open(Sheet.MUSIC)
                },leadingIcon = { Icon(icons.MoreHoriz,null) })
                if (id == TileId.CLOCK && page == null) DropdownMenuItem({
                    Text(if (h.analogue) "Switch to digital" else "Switch to analogue")
                }, {
                    actionsOpen = false
                    h.analogue = !h.analogue
                    h.storage.setting(h.member,"analogue",h.analogue)
                })
                DropdownMenuItem({ Text("Open $name full screen") }, {
                    actionsOpen = false
                    expand()
                },leadingIcon = { Icon(icons.Fullscreen,null) })
                if (canUnfocus) {
                    DropdownMenuItem({ Text("Focus only $name") }, {
                        actionsOpen = false
                        solo()
                    })
                    DropdownMenuItem({ Text("Unfocus $name") }, {
                        actionsOpen = false
                        save(layout.select(id))
                    })
                }
                if (h.layout.order.size > 1) DropdownMenuItem({ Text("Remove $name") }, {
                    actionsOpen = false
                    h.saveLayout(h.layout.withTile(id,false))
                },leadingIcon = { Icon(icons.Close,null) })
                HorizontalDivider()
                FocusSizeOptions(id,layout) { size ->
                    actionsOpen = false
                    save(layout.resize(id,size))
                }
            }
        }
    }

    Box(tile.background(Brush.linearGradient(listOf(lerp(ink,mint,.18f),ink,lerp(ink,mint,.11f))))
        .then(if (typing) Modifier else Modifier.wallSpreadToExpand(expand)).testTag("focused-${id.name}")) {
        CompositionLocalProvider(LocalContentColor provides frost, LocalExpandWidget provides expand) {
            if (id == TileId.CLOCK && h.analogue && page == null) {
                AnalogueClockDisplay(localTime(h.now),Modifier.fillMaxSize().then(surfaceActions)
                    .wallTaps(showActions,solo,expand).padding(10.dp))
                FullScreenAndActions(Modifier.align(Alignment.TopEnd).padding(4.dp))
                ResizeCorners(name)
                return@CompositionLocalProvider
            }
            if (id == TileId.MEDIA && page == null) MediaBackdrop()
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val title = page?.title ?: name
                    if (typing) {
                        Text(title,Modifier.weight(1f).padding(start = 28.dp),color = mint,
                            style = MaterialTheme.typography.titleMedium,maxLines = 1,overflow = TextOverflow.Ellipsis)
                        IconButton({ focus.clearFocus() }) { Icon(icons.KeyboardHide,"Hide keyboard",tint = mint) }
                    } else {
                        Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                            .clickable(interactionSource = null,indication = null,onClick = showActions)
                            .then(surfaceActions).padding(start = 28.dp, end = 8.dp),contentAlignment = Alignment.CenterStart) {
                            Text(title,color = mint,style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,overflow = TextOverflow.Ellipsis)
                        }
                        FullScreenAndActions()
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()
                    .then(if (typing) Modifier else Modifier.wallTaps(showActions,solo,expand))) {
                    body?.Content { content(id) }
                }
            }
            if (!typing) ResizeCorners(name)
        }
    }
}

@Composable internal fun FocusWall(grid: CardLayout, notices: Map<String,Int>, live: LiveCard, weather: WeatherState,
    content: @Composable (TileId) -> Unit, controls: @Composable BoxScope.(Boolean,TileFullScreenMotion?) -> Unit) {
    val h = hub
    var layout by remember(h.member.id,grid.order) {
        mutableStateOf(FocusLayout.restore(h.storage.value(h.member,"wall"),grid))
    }
    val drag = remember { WallDrag() }
    val resizeTargets = remember { WallResizeTargets() }
    var resizeDraft by remember(layout) { mutableStateOf<FocusLayout?>(null) }
    var inputOwner by remember { mutableStateOf<TileId?>(null) }
    val focus = LocalFocusManager.current
    val ime = WindowInsets.ime
    val display = LocalDensity.current
    val keyboardVisible by remember(ime,display) { derivedStateOf { ime.getBottom(display) > 0 } }
    val editing = inputOwner?.takeIf { keyboardVisible && h.sheet == null && it in layout.focused }
    var fullScreen by rememberSaveable(h.member.id,grid.order) { mutableStateOf<String?>(null) }
    var presented by remember(h.member.id,grid.order) {
        mutableStateOf(grid.order.find { it.name == fullScreen }?.let { TileFullScreenMotion(it,restored = true) })
    }
    val motion = presented
    val open = motion?.id?.let { it.name == fullScreen } == true
    LaunchedEffect(motion,open) {
        if (motion != null) {
            motion.animate(open)
            if (!open) presented = null
        }
    }
    val bodies = layout.focused.associateWith { id -> key(id) {
        val holder = rememberSaveableStateHolder()
        remember(h,holder) { WallCardBody(CardActions(h,holder)) }
    } }
    val fullCard = bodies[motion?.id]?.takeIf { it.actions.current != null }
    val save: (FocusLayout) -> Unit = {
        layout = it
        h.storage.value(h.member,"wall",it.encode())
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var wallCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val preferredSources = remember(h.member.id,grid.order) { mutableMapOf<TileId,TileFullScreenSource>() }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().testTag("wall-grid")
        .onGloballyPositioned { wallCoordinates = it; origin = it.positionInRoot() }) {
        if (maxWidth <= 0.dp || maxHeight <= 0.dp) return@BoxWithConstraints
        val widthPx = constraints.maxWidth
        val heightPx = constraints.maxHeight
        val density = LocalDensity.current
        val viewport = remember(h.member.id,grid.order,maxWidth,maxHeight) { WallViewport() }
        DisposableEffect(viewport) { onDispose { viewport.motion?.cancel() } }
        val expand: (TileId,TileFullScreenSource) -> Unit = { id,source ->
            if (presented == null) {
                focus.clearFocus()
                presented = TileFullScreenMotion(id,source,source.frameIn(wallCoordinates))
                fullScreen = id.name
            }
        }
        val geometry = remember(layout.focused.size,maxWidth,maxHeight,viewport.anchor) {
            WallGeometry(maxWidth.value,maxHeight.value,layout.focused.size,viewport.anchor)
        }
        val wall = remember(layout) { WidgetWall(layout.order,layout.focused.first()) }
        val displayedLayout = resizeDraft ?: layout
        val area = remember(geometry,displayedLayout) { geometry.focusArea(displayedLayout) }
        val stage = animateSizeAsState(area.size,
            if (resizeDraft != null) snap() else spring(dampingRatio = .72f,stiffness = 420f),label = "Focus area")
        val scope = rememberCoroutineScope()
        val pitchPx = geometry.pitch*density.density
        val latest by rememberUpdatedState(layout)
        val persist by rememberUpdatedState(save)
        val current by rememberUpdatedState(wall)
        val currentGeometry by rememberUpdatedState(geometry)
        fun settle(target: IntOffset, velocity: Offset = Offset.Zero, solo: Boolean = false) {
            viewport.motion?.cancel()
            viewport.target = target
            val destination = currentGeometry.bounds(target).center
            val offset = viewport.position - destination
            viewport.motion = scope.launch {
                // Pan and expand concurrently. Carry only velocity towards
                // the destination so a fast release can't overshoot a card.
                var end = destination
                launch {
                    fun speed(delta: Float, v: Float) = if (v*delta < 0f) v.coerceIn(-6f,6f) else 0f
                    animate(Offset.VectorConverter,offset,Offset.Zero,
                        Offset(speed(offset.x,velocity.x),speed(offset.y,velocity.y)),
                        spring(dampingRatio = .79f,stiffness = 340f,visibilityThreshold = Offset(.001f,.001f))) { value,_ ->
                        viewport.position = end + value
                    }
                }
                if (target != IntOffset.Zero || solo) {
                    viewport.collapse()
                    val next = latest.select(current.at(target.x,target.y),true)
                    viewport.anchor += target
                    viewport.position -= destination
                    viewport.target = IntOffset.Zero
                    end = Offset.Zero
                    persist(next)
                }
                animate(viewport.zoom,1f,animationSpec = spring(dampingRatio = .82f,stiffness = 365f,
                    visibilityThreshold = .001f)) { value,_ -> viewport.zoom = value }
            }
        }
        val commit: (FocusLayout) -> Unit = { next ->
            viewport.motion?.cancel()
            viewport.position = Offset.Zero
            viewport.target = IntOffset.Zero
            viewport.zoom = 1f
            save(next)
        }
        val band by remember(viewport) { derivedStateOf { viewport.position.round() } }
        val candidate by remember(viewport,wall,geometry) { derivedStateOf {
            viewport.target ?: wall.landing(geometry,viewport.position,Offset.Zero)
        } }
        val cells = remember(geometry,band,area.size) {
            val halfWidth = widthPx/(2*pitchPx)+.5f
            val halfHeight = heightPx/(2*pitchPx)+.5f
            val visible = Rect(band.x-halfWidth,band.y-halfHeight,band.x+halfWidth,band.y+halfHeight)
            val shift = geometry.focusCentre(area.size.width,area.size.height)
            val focusedView = visible.translate(shift)
            buildList {
                for (y in band.y-geometry.radiusY..band.y+geometry.radiusY)
                    for (x in band.x-geometry.radiusX..band.x+geometry.radiusX) {
                        val cell = IntOffset(x,y)
                        val bounds = geometry.bounds(cell)
                        if (geometry.inBlock(cell) || bounds.overlaps(visible) || bounds.overlaps(focusedView)) add(cell)
                    }
            }.sortedBy { it.x*it.x + it.y*it.y }
        }
        val nearest = remember(cells,wall) {
            cells.asReversed().associateBy { wall.at(it.x,it.y) }
        }
        // Shared state per widget, even if several copies are visible.
        val summaries = nearest.keys.associateWith { id -> key(id) {
            val info = summary(id,notices,live,weather)
            remember(info) { info }
        } }
        val cornerGestures = with(resizeTargets) {
            Modifier.resizeGestures(editing == null,origin,layout) { tile,scale,finished ->
                val next = scale?.let { layout.resize(tile,it) }
                resizeDraft = if (finished) null else next
                if (finished && next != null) commit(next)
            }
        }
        Box(Modifier.fillMaxSize().then(if (motion != null) Modifier.clearAndSetSemantics {} else Modifier)
            .then(cornerGestures).pointerInput(viewport,pitchPx,editing) {
            if (editing != null) return@pointerInput
            val tracker = VelocityTracker()
            var panning = false
            detectDragGestures(
                onDragStart = {
                    tracker.resetTracking()
                    panning = resizeTargets.grabbed == null
                    if (panning) {
                        viewport.motion?.cancel()
                        viewport.target = null
                        viewport.motion = scope.launch { viewport.collapse() }
                    }
                },
                onDragCancel = { if (panning) settle(IntOffset.Zero) },
                onDragEnd = {
                    if (panning) {
                        val speed = tracker.calculateVelocity()
                        val velocity = Offset(-speed.x/pitchPx,-speed.y/pitchPx)
                        settle(current.landing(currentGeometry,viewport.position,velocity),velocity)
                    }
                }
            ) { change,delta ->
                if (panning && drag.tile == null && resizeTargets.grabbed == null) {
                    change.consume()
                    tracker.addPosition(change.uptimeMillis,change.position)
                    viewport.position -= delta/pitchPx
                }
            }
        }.graphicsLayer {
            // Keep pointer coordinates fixed and move the entire mosaic together.
            translationX = -viewport.position.x*pitchPx
            translationY = -viewport.position.y*pitchPx
        }) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                val size = stage.value
                val shift = geometry.focusCentre(size.width,size.height)
                val zoom = viewport.zoom
                scaleX = 1f+(geometry.magnification(size.width,size.height)-1f)*zoom
                scaleY = scaleX
                translationX = -shift.x*zoom*pitchPx*scaleX
                translationY = -shift.y*zoom*pitchPx*scaleY
            }) {
                cells.forEach { cell -> key(viewport.anchor + cell) {
                    val id = wall.at(cell.x,cell.y)
                    val primary = nearest[id] == cell && id !in layout.focused
                    val source = rememberFullScreenSource(id,preferredSources.takeIf { primary })
                    val hot = drag.target == id
                    val frame = remember(geometry,viewport) { PreviewFrame(cell,geometry,stage,viewport) }
                    val selected by remember(geometry,wall,viewport) { derivedStateOf { candidate == cell } }
                    val tile = frame.place(widthPx,heightPx).onGloballyPositioned { source.tile = it }
                        // At rest the central cell is covered by one or more live widgets.
                        // Only their own bounds should receive long-press drops.
                        .then(if (cell == IntOffset.Zero) Modifier else Modifier.wallTarget(id,drag))
                        .then(if (hot) Modifier.border(2.dp,mint) else Modifier)
                        .drawWithContent {
                            drawContent()
                            if (!hot) {
                                val highlight = if (selected) (1f-viewport.zoom).coerceIn(0f,1f) else 0f
                                drawRect(Color.Black.copy(.5f - .42f*highlight))
                            }
                        }
                        .then(if (primary) Modifier else Modifier.clearAndSetSemantics {})
                        .wallDrag(id,drag,layout,commit,resizeTargets)
                        .wallGestures(id,layout,commit,{ expand(id,source) }) { settle(cell,solo = true) }
                    Box(tile) { WallPreview(id,summaries.getValue(id),primary,weather,frame) }
                } }
            }
            if (editing != null) Box(Modifier.matchParentSize().background(Color.Black.copy(.52f))
                .clickable(interactionSource = null,indication = null) { focus.clearFocus() })
            FocusStage(viewport,area,stage,layout,resizeDraft != null,drag,resizeTargets,commit,expand,bodies,
                fullCard,preferredSources,editing,
                onFocus = { id,hasFocus ->
                    if (hasFocus) inputOwner = id else if (inputOwner == id) inputOwner = null
                },content)
        }
        drag.tile?.let { tile ->
            Text(h.tileTitle(tile),Modifier.offset { (drag.point - origin).round() }
                .graphicsLayer { translationX = -size.width/2; translationY = -size.height-20f }
                .background(mint,CircleShape).padding(horizontal = 20.dp,vertical = 12.dp),color = ink)
        }
        if (editing == null) controls(motion == null && drag.tile == null && bodies.values.none { it.actions.current != null },motion)
        if (motion != null) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = motion.progress }
                .background(ink.copy(.66f)).pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                })
            CompositionLocalProvider(LocalCardActions provides fullCard?.actions,LocalTileFullScreenMotion provides motion) {
                Box(Modifier.fillMaxSize().imePadding()) {
                    Box(Modifier.fillMaxSize().then(motion.surface())) {
                        WidgetFullScreen(motion.id,weather,content,fullCard) {
                            if (fullScreen != null) {
                                focus.clearFocus()
                                motion.start = motion.source?.frameIn(wallCoordinates)
                                    ?: preferredSources[motion.id]?.frameIn(wallCoordinates) ?: motion.start
                                fullScreen = null
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun BoxScope.FocusStage(viewport: WallViewport, area: FocusArea, stage: State<Size>,
    layout: FocusLayout, resizing: Boolean, drag: WallDrag, resizeTargets: WallResizeTargets,
    commit: (FocusLayout) -> Unit, expand: (TileId,TileFullScreenSource) -> Unit,
    bodies: Map<TileId,WallCardBody>, fullCard: WallCardBody?, preferred: MutableMap<TileId,TileFullScreenSource>,
    editing: TileId?, onFocus: (TileId,Boolean) -> Unit, content: @Composable (TileId) -> Unit) {
    val visible by remember(viewport) { derivedStateOf { viewport.zoom > 0f } }
    if (!visible) return
    val w = stage.value.width
    val ht = stage.value.height
    val bounds = if (editing == null) Modifier.size(w.dp,ht.dp)
        else Modifier.imePadding().padding(10.dp).sizeIn(maxWidth = 760.dp,maxHeight = 640.dp).fillMaxSize()
    Box(Modifier.align(Alignment.Center).then(bounds).graphicsLayer {
        alpha = viewport.zoom.coerceIn(0f,1f)
    }.background(ink)) {
        layout.focused.forEachIndexed { i,id -> key(id) {
            val source = rememberFullScreenSource(id,preferred)
            val rect = area.frames[i]
            val offset by animateOffsetAsState(rect.center-area.size.center,
                if (resizing) snap() else spring(.72f,420f),label = "Widget position")
            val extent by animateSizeAsState(rect.size,if (resizing) snap() else spring(.72f,420f),label = "Widget size")
            val frame = RoundedCornerShape(focusTileCornerRadius)
            // Keep the same composition and input connection while the IME
            // animates. Other focused cards keep their forms but receive no taps.
            val typing = id == editing
            val placement = if (typing) Modifier.fillMaxSize() else Modifier
                .layout { measurable, _ ->
                    // Measure against the animated frame so the content reflows
                    // at the same density throughout the resize.
                    val width = extent.width.dp.roundToPx().coerceAtLeast(1)
                    val height = extent.height.dp.roundToPx().coerceAtLeast(1)
                    val child = measurable.measure(Constraints.fixed(width,height))
                    layout(width,height) { child.placeRelative(0,0) }
                }
                .graphicsLayer {
                    translationX = offset.x*density
                    translationY = offset.y*density
                }
            val tile = Modifier.align(Alignment.Center)
                .onFocusChanged { onFocus(id,it.hasFocus) }.focusGroup()
                .then(if (editing != null && !typing) Modifier.layout { measurable,constraints ->
                    val child = measurable.measure(constraints)
                    layout(child.width,child.height) {}
                } else Modifier)
                .then(placement).padding(2.dp).onGloballyPositioned { source.tile = it }.wallTarget(id,drag).clip(frame)
                .border(2.dp,if (drag.target == id) frost else mint.copy(.9f),frame)
                .then(if (editing != null) Modifier else with(resizeTargets) { Modifier.resizeTarget(id) }
                    .wallDrag(id,drag,layout,commit,resizeTargets))
            val body = bodies.getValue(id)
            CompositionLocalProvider(LocalCardActions provides body.actions) {
                FocusedWidget(id,tile.profileTurn(i),layout,typing,source,commit,{ expand(id,source) },
                    body.takeUnless { it === fullCard },content)
            }
        } }
    }
}

private data class Summary(val icon: ImageVector, val value: String, val note: String = "", val numeric: Boolean = false, val cover: android.graphics.Bitmap? = null, val shortTitle: String? = null)

private val shortTime = DateTimeFormatter.ofPattern("HH:mm")
private val dayAndDate = DateTimeFormatter.ofPattern("EEE, d MMM")

private fun pluginSummary(plugin: Plugin, h: Hub): Summary {
    if (plugin.stock) {
        val items = h.plugins.stock(plugin).items
        val low = items.filter { it.low }
        return when {
            items.isEmpty() -> Summary(plugin.icon,"No supplies","Add an item to start")
            low.isEmpty() -> Summary(plugin.icon,"All stocked up","${items.size} tracked")
            else -> Summary(plugin.icon,"${low.size} to restock",low.joinToString { "${it.name} · ${it.count}" })
        }
    }
    val checks = plugin.blocks.filterIsInstance<Block.Check>()
    val block = plugin.blocks.firstOrNull { it is Block.Counter || it is Block.Clock || it is Block.Check }
        ?: plugin.blocks.first()
    return when (block) {
        is Block.Counter -> Summary(plugin.icon,"${h.plugins.value(plugin,block)} / ${block.max}",block.label,true)
        is Block.Clock -> Summary(plugin.icon,java.time.Instant.ofEpochMilli(h.now).atZone(block.zone).format(shortTime),block.label,true)
        is Block.Check -> {
            val todo = checks.filter { h.plugins.value(plugin,it) == 0 }
            Summary(plugin.icon,if (todo.isEmpty()) "All done" else "${todo.size} left",todo.firstOrNull()?.label.orEmpty())
        }
        is Block.Label -> Summary(plugin.icon,block.text)
        is Block.Action -> Summary(plugin.icon,block.label)
        Block.Stock -> error("Stock must be a standalone plugin")
    }
}

@Composable private fun summary(id: TileId, notices: Map<String,Int>, live: LiveCard, weather: WeatherState): Summary {
    val h = hub
    val now = localTime(h.now)
    val entry = h.timers.primary(h.now)
    val timer = entry?.countdown ?: Countdown(h.timers.duration)
    val timerState = when {
        timer.running(h.now) -> "Remaining"
        timer.end > 0 -> "Time’s up"
        entry != null -> "Paused"
        else -> "Ready"
    }
    val source = if (id == TileId.LIVE && live != LiveCard.SUGGESTIONS) TileId.valueOf(live.name) else id
    return when (source) {
        TileId.TIMER -> Summary(icons.Timer,timer.display(h.now),
            if (h.timers.entries.size > 1) "${h.timers.entries.size} timers · $timerState" else timerState,true)
        TileId.CLOCK -> if (h.analogue) Summary(icons.Schedule,now.format(dayAndDate))
            else Summary(icons.Schedule,now.format(shortTime),now.format(dayAndDate),true)
        TileId.WEATHER -> weather.data?.let {
            Summary(weatherIcon(it.code),"${it.degrees}°C",conditions(it.code),numeric = true)
        } ?: Summary(icons.CloudQueue,when {
            weather.city == null -> "Choose a city"
            weather.failed -> "Weather unavailable"
            else -> "Updating…"
        },weather.city?.label.orEmpty())
        TileId.AGENDA -> {
            val event = remember(h.agenda.calendars,h.now/60000) {
                h.agenda.calendars.asSequence().flatMap { it.events.asSequence() }
                    .filter { maxOf(it.end,it.start).toEpochMilli() >= h.now }.minByOrNull { it.start }
            }
            val forecast = weather.data?.let { "${it.degrees}°C · ${conditions(it.code)}" }
            if (event == null) Summary(icons.CalendarMonth,forecast ?: "No upcoming events",
                if (forecast != null) "No upcoming events" else weather.city?.label.orEmpty(),
                shortTitle = if (forecast != null) "Weather" else "Calendar")
            else {
                val start = event.start.atZone(now.zone)
                val day = if (start.toLocalDate() == now.toLocalDate()) "Today" else start.format(dayAndDate)
                val at = if (event.allDay) "All day" else start.format(shortTime)
                Summary(icons.CalendarMonth,event.name,listOfNotNull(day,at,forecast).joinToString(" · "))
            }
        }
        TileId.MEDIA -> {
            val info = LocalMediaMetadata.current
            val cast = Casting.session(false)?.player?.nowPlaying?.collectAsState()?.value
            val receiver = Casting.session(true)?.air
            val air = receiver.displayTrack()
            when {
                cast?.state in listOf("PLAYING","PAUSED","BUFFERING") -> Summary(icons.Cast,cast?.title ?: "Google Cast","Google Cast")
                air != null -> Summary(icons.Airplay, air.title.orEmpty(), air.artist ?: "AirPlay",
                    cover = receiver?.cover?.collectAsState()?.value)
                else -> Summary(icons.GraphicEq,info?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: "Nothing playing",
                    info?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),cover = info?.artwork())
            }
        }
        TileId.LIVE -> Summary(icons.AutoAwesome,when {
            timer.running(h.now) -> "Check the timer"
            now.hour in 11..13 || now.hour in 17..19 -> "Browse recipes"
            now.hour in 8..16 -> "Focus for 25 minutes"
            dayPeriod(now.hour) == "tonight" -> "Dim the display"
            else -> h.clips.firstOrNull()?.title ?: "Kitchen timer"
        },"Suggested now")
        TileId.AGENT -> Summary(icons.Forum,when {
            h.asking -> "Thinking…"
            h.reply.isNotEmpty() -> "Reply ready"
            else -> "Ask a question"
        })
        TileId.NOTICES -> Summary(icons.Notifications,when {
            !h.showNotices -> "Summaries off"
            !h.music.allowed -> "Access needed"
            notices.isEmpty() -> "All clear"
            else -> "${notices.values.sum()} new"
        })
        TileId.SAVED -> Summary(Icons.AutoMirrored.Rounded.MenuBook,h.clips.firstOrNull()?.title ?: "Nothing saved",
            if (h.clips.isEmpty()) "" else "${h.clips.size} saved")
        TileId.RECIPES -> {
            val recipes = remember(h.clips) { h.clips.filter { it.recipe != null } }
            Summary(icons.RestaurantMenu,recipes.firstOrNull()?.title ?: "Find or import a recipe",
                if (recipes.isEmpty()) "" else "${recipes.size} saved")
        }
        TileId.DEVICES -> Summary(icons.Home,when {
            h.busy -> "Refreshing…"
            h.devices.isEmpty() -> "No devices"
            else -> "${h.devices.count { it.state == "on" }} on"
        }, if (h.devices.isEmpty()) "Home Assistant" else "${h.devices.count { it.available }} available")
        else -> h.plugins.find(id.pluginId)?.let { pluginSummary(it,h) } ?: Summary(icons.Extension,"Unavailable")
    }
}

@Composable private fun WallPreview(id: TileId, info: Summary, primary: Boolean, weather: WeatherState,
    frame: PreviewFrame) {
    val maxWidth = frame.width
    val maxHeight = frame.height
    val h = hub
    val timer = info.icon == icons.Timer
    val tone = if (id == TileId.TIMER && h.timer.remaining(h.now) in 1L..60000L) peach else mint
    val base = lerp(ink,LocalAccents.current.shadow,.73f)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
        lerp(base,tone,.11f),lerp(base,tone,.22f),base)))) {
        if (id == TileId.CLOCK && h.analogue) {
            AnalogueClockDisplay(localTime(h.now), Modifier.fillMaxSize()
                .then(frame.content(TransformOrigin.Center,1.4f)).padding(8.dp)
                .then(if (primary) Modifier.testTag("summary-${id.name}") else Modifier))
            return@Box
        }
        val compact = maxWidth < 200.dp || maxHeight < 140.dp
        val pad = when {
            maxHeight < 110.dp || maxWidth < 125.dp -> 6.dp
            compact -> 10.dp
            maxWidth < 300.dp -> 16.dp
            else -> 23.dp
        }
        val available = maxHeight-pad*2
        val labelPadding = if (maxWidth < 135.dp) 5.dp else 10.dp
        val note = info.note.isNotEmpty() && available > 110.dp
        val label = when {
            timer && !note -> info.note
            compact && id == TileId.AGENDA -> info.shortTitle ?: "Calendar"
            compact && id == TileId.SAVED -> "Saved"
            compact && id == TileId.DEVICES -> "Devices"
            else -> h.tileTitle(id)
        }
        val art = minOf(maxHeight*.68f,maxWidth*.74f)
        val cover = info.cover
        if (cover != null) {
            Image(cover.asImageBitmap(),null,frame.content(TransformOrigin.Center,crop = true).fillMaxSize(),
                contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(base.copy(.14f),base.copy(.24f),base.copy(.93f)))))
        } else {
            val motif = Modifier.align(Alignment.TopEnd).then(frame.content(TransformOrigin(1f,0f),1.4f))
                .offset(art*.09f,-art*.06f).size(art)
            when {
                timer -> {
                    val fraction = h.timer.remaining(h.now).toFloat() / h.timer.duration.coerceAtLeast(1)
                    val ring = motif.padding(art*.13f)
                    CircularProgressIndicator({fraction},ring,color = tone.copy(.70f),
                        trackColor = tone.copy(.13f),strokeWidth = art*.055f)
                }
                id == TileId.CLOCK -> {
                    Canvas(motif) {
                        val r = size.minDimension/2
                        for (i in 0 until 36) {
                            val angle = i*Math.PI/18
                            val point = Offset(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat()) * r
                            drawLine(tone.copy(.4f),center + point*.64f,center + point*(if (i%3 == 0) .97f else .81f),
                                r*.028f,StrokeCap.Round)
                        }
                        drawCircle(tone.copy(.27f),r*.52f)
                    }
                }
                id == TileId.AGENDA && weather.data != null -> {
                    val code = weather.data.code
                    Icon(when (code) {
                        0 -> if (localTime(h.now).hour in 7..18) icons.WbSunny else icons.Nightlight
                        in 51..67, in 80..82 -> icons.WaterDrop
                        in 71..77 -> icons.AcUnit
                        else -> icons.Cloud
                    },null,motif,tint = tone.copy(.48f))
                }
                else -> {
                    Canvas(motif) { flower(10,tone.copy(.12f)) }
                    Icon(info.icon,null,motif.padding(art*.21f),tint = tone.copy(.46f))
                }
            }
        }
        val cap = if (timer) 82f else if (info.numeric) 64f else if (compact) 23f else 34f
        Row(frame.content(TransformOrigin(0f,0f)).padding(pad)
            .background(base.copy(.55f),RoundedCornerShape(4.dp))
            .padding(horizontal = labelPadding,vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(info.icon,null,Modifier.size(14.dp),tint = tone)
            Text(label,color = frost,style = MaterialTheme.typography.labelMedium,maxLines = 1,overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.align(Alignment.BottomStart).then(frame.content(TransformOrigin(0f,1f),1.4f)).padding(pad),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val room = (available-30.dp-if (note) 22.dp else 0.dp).coerceAtLeast(14.dp)
            Box(Modifier.heightIn(max = room)) {
                val heightLimit = with(LocalDensity.current) { (room*.88f).toSp().value }
                val widthLimit = if (info.numeric) cap else with(LocalDensity.current) {
                    ((maxWidth-pad*2)/6.45f).toSp().value
                }
                val largest = minOf(cap,heightLimit,widthLimit).coerceAtLeast(12f)
                BasicText(info.value,Modifier.fillMaxWidth().then(if (primary) Modifier.testTag("summary-${id.name}") else Modifier),
                    style = TextStyle(color = if (timer) tone else frost,
                        fontFamily = if (info.numeric) numberFont else headingFamily,
                        fontWeight = FontWeight.SemiBold.adjusted(),lineHeight = 1.05.em),
                    maxLines = if (info.numeric) 1 else if (available < 200.dp) 2 else 3,
                    overflow = if (info.numeric) TextOverflow.Clip else TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minOf(15f,largest).sp,largest.sp,1.sp))
            }
            if (note) Text(info.note,color = tone,style = MaterialTheme.typography.bodySmall,
                maxLines = if (available > 250.dp) 2 else 1,overflow = TextOverflow.Ellipsis)
        }
    }
}
