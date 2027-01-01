package dev.homecentre

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

internal class CardEditor {
    var draft by mutableStateOf<CardLayout?>(null)
    var reveal by mutableStateOf<TileId?>(null)
    var resized = false
    var frozen by mutableStateOf<LiveCard?>(null)
    val editing get() = draft != null
    val bounds = mutableMapOf<TileId, Rect>()
    var target by mutableStateOf<TileId?>(null)
    fun commit(h: Hub) {
        val value = draft ?: return
        val auto = !resized && value.order == h.layout.order && value != CardLayout()
        val widths = value.widths.mapIndexed { row, fraction ->
            if (auto && h.layout.widths[row] == 0 && value.order.drop(row*2).take(2).none { it in value.pins }) 0
            else fraction
        }
        h.saveLayout(value.copy(widths = widths))
        cancel()
    }
    fun cancel() { reveal = null; resized = false; draft = null; frozen = null; target = null }
}

@Composable internal fun EditBar(editor: CardEditor) {
    val h = hub
    Row(Modifier.fillMaxWidth().background(ink.copy(.92f), CircleShape).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(editor::cancel) { Icon(icons.Close, "Cancel layout") }
        var adding by remember { mutableStateOf(false) }
        val draft = editor.draft ?: return@Row
        val available = (TileId.entries + h.plugins.installed.map { it.tile }).filter { it !in draft.order }
        Box {
            FilledTonalButton({ adding = true }, enabled = available.isNotEmpty()) {
                Icon(icons.Add, null)
                Text("Add tile")
            }
            DropdownMenu(adding, { adding = false }) {
                available.forEach { tile ->
                    DropdownMenuItem({ Text(h.tileTitle(tile)) }, {
                        editor.draft = draft.withTile(tile, true)
                        editor.reveal = tile
                        adding = false
                    }, leadingIcon = { Icon(when (tile) {
                        TileId.TIMER -> icons.Timer
                        TileId.AGENT -> icons.AutoAwesome
                        TileId.NOTICES -> icons.Notifications
                        TileId.DEVICES -> icons.Home
                        TileId.SAVED -> icons.MenuBook
                        TileId.RECIPES -> icons.RestaurantMenu
                        TileId.WEATHER -> icons.CloudQueue
                        else -> icons.Extension
                    }, null) })
                }
            }
        }
        TextButton({ editor.draft = CardLayout(); editor.resized = false }) { Text("Reset layout", color = sky) }
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (maxWidth > 360.dp) Text("Drag labels to swap  ·  Drag corners to resize", maxLines = 1)
        }
        Button({ editor.commit(h) },
            colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = ink)) { Text("Done") }
    }
}

private val LiveCard.title get() = when (this) {
    LiveCard.TIMER -> "Timer"
    LiveCard.NOTICES -> "Notifications"
    LiveCard.AGENT -> "Agent"
    LiveCard.SUGGESTIONS -> "Suggestions"
}

@Composable internal fun CardGrid(editor: CardEditor, layout: CardLayout, current: LiveCard,
    playing: Boolean, active: Boolean, mediaWeight: Float, content: @Composable (TileId) -> Unit) {
    val density = LocalDensity.current
    val scale = density.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 825.dp * scale
        val gap = 18.dp
        val width = maxWidth - gap
        val height = (maxHeight - gap).coerceAtLeast(560.dp * scale)
        val minWidth = (380.dp * scale / width.coerceAtLeast(1.dp)).coerceAtMost(.5f)
        val minHeight = 260.dp * scale / height
        val top = height * (if (layout.top == 0) .465f else layout.top / 100f)
            .coerceIn(minHeight, 1f - minHeight)
        val adaptiveOrder = buildList {
            if (active) add(TileId.LIVE)
            if (playing) add(TileId.MEDIA)
            add(TileId.CLOCK); add(TileId.AGENDA)
            if (!playing) add(TileId.MEDIA)
            if (!active) add(TileId.LIVE)
        }
        val order = if (wide || editor.editing || layout != CardLayout()) layout.order else adaptiveOrder
        val fractions = List(layout.widths.size) { row ->
            val saved = layout.widths[row]
            val automatic = if (row == 0) .448f else mediaWeight / (1f + mediaWeight)
            (if (saved == 0) automatic else saved / 100f).coerceIn(minWidth, 1f - minWidth)
        }
        val frozen = layout.copy(order = order, widths = fractions.map { (it * 100).roundToInt() })
        val scroll = rememberScrollState()
        LaunchedEffect(editor.reveal, order.size) {
            if (editor.reveal != null) {
                withFrameNanos { }
                scroll.animateScrollTo(scroll.maxValue)
                editor.reveal = null
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(gap)) {
            repeat(if (wide) fractions.size else order.size) { row ->
                val start = if (wide) row*2 else row
                val id = order[start]
                val columns = if (wide && start+1 < order.size) 2 else 1
                val narrow = (layout.heights[id]
                    ?: when (id) { TileId.CLOCK -> 260; TileId.AGENDA -> 344; else -> 312 }).dp * scale
                val rowHeight = when {
                    !wide || row >= 2 -> narrow
                    fractions.size == 1 -> height
                    row == 0 -> top
                    else -> height - top
                }
                Row(Modifier.fillMaxWidth().height(rowHeight), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(columns) { col ->
                        val tile = order[start + col]
                        val fraction = if (!wide) 1f else if (col == 0) fractions[row] else 1f - fractions[row]
                        EditableCard(Modifier.weight(fraction).fillMaxHeight().profileTurn(start + col), editor, tile, current, frozen,
                            previous = order.getOrNull(start + col - if (wide) 2 else 1),
                            left = wide && col == 1, up = wide && row == 1, resize = { delta ->
                                with(density) {
                                    if (wide) {
                                        val x = (fractions[row] + delta.x.toDp() / width).coerceIn(minWidth, 1f-minWidth)
                                        val y = ((top + delta.y.toDp()) / height).coerceIn(minHeight, 1f-minHeight)
                                        val sizes = frozen.widths.toMutableList()
                                        sizes[row] = (100*x).roundToInt().coerceIn(30,70)
                                        if (row < 2) frozen.copy(widths = sizes, top = (100*y).roundToInt().coerceIn(30,70))
                                        else {
                                            val heights = frozen.heights.toMutableMap()
                                            heights[id] = ((narrow + delta.y.toDp()).value/scale).roundToInt().coerceIn(260,660)
                                            frozen.copy(widths = sizes, heights = heights)
                                        }
                                    } else {
                                        val sizes = frozen.heights.toMutableMap()
                                        sizes[tile] = ((narrow + delta.y.toDp()).value/scale).roundToInt().coerceIn(260,660)
                                        frozen.copy(heights = sizes)
                                    }
                                }
                            }) { content(tile) }
                    }
                }
            }
        }
    }
}

@Composable private fun EditableCard(modifier: Modifier, editor: CardEditor, tile: TileId,
    current: LiveCard, layout: CardLayout, previous: TileId?, left: Boolean, up: Boolean,
    resize: (Offset) -> CardLayout, content: @Composable () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val latest by rememberUpdatedState(layout)
    val live by rememberUpdatedState(current)
    val resizeFromHere by rememberUpdatedState(resize)
    val pinned = tile in layout.pins
    val label = hub.tileTitle(tile)
    val title = if (tile == TileId.LIVE) current.title else label
    var movement by remember(tile) { mutableStateOf(Offset.Zero) }
    var moving by remember(tile) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(38.dp)
    fun begin() {
        if (!editor.editing) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            editor.draft = latest
            editor.frozen = live
        }
    }
    Box(modifier.zIndex(if (moving) 1f else 0f)
        .onGloballyPositioned { editor.bounds[tile] = Rect(it.positionInRoot(), it.size.toSize()) }
        .semantics {
            contentDescription = "Edit $label"
            onLongClick("Edit cards") { begin(); true }
        }.pointerInput(tile) {
            awaitEachGesture {
                val first = awaitFirstDown(false)
                val start = if (!editor.editing) {
                    val held = awaitLongPressOrCancellation(first.id) ?: return@awaitEachGesture
                    begin()
                    held
                } else {
                    // Leave the edges free for scrolling through longer dashboards.
                    if (first.isConsumed || kotlin.math.abs(first.position.y - size.height/2f) > 48.dp.toPx())
                        return@awaitEachGesture
                    awaitTouchSlopOrCancellation(first.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                }
                moving = true
                val origin = editor.bounds[tile]?.topLeft ?: Offset.Zero
                try {
                    while (true) {
                        val point = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == start.id } ?: break
                        if (point.isConsumed) break
                        movement = point.position - first.position
                        point.consume()
                        editor.target = editor.bounds.entries.firstOrNull {
                            it.key in latest.order && it.key != tile && it.value.contains(origin + point.position)
                        }?.key
                        if (!point.pressed) {
                            editor.target?.let { editor.draft = editor.draft?.swap(tile, it) }
                            break
                        }
                    }
                } finally {
                    editor.target = null
                    moving = false
                    movement = Offset.Zero
                }
            }
        }) {
        val drop = editor.target == tile
        Glass(Modifier.fillMaxSize().graphicsLayer {
            translationX = movement.x; translationY = movement.y
            alpha = if (moving) .84f else 1f
        }.border(if (drop) 4.dp else 1.dp, if (drop || moving) mint else Color.Transparent, shape)) {
            content()
            if (editor.editing) {
                Box(Modifier.matchParentSize().background(ink.copy(if (drop) .22f else .52f))
                    .pointerInput(Unit) { /* Shield widget actions while arranging. */ })
                Row(Modifier.align(Alignment.Center).background(ink, CircleShape).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(icons.DragIndicator, null, tint = sky)
                    if (previous != null && layout.order.size > 4) {
                        IconButton({ editor.draft = layout.swap(tile,previous) }) {
                            Icon(icons.ArrowUpward, "Move $label up", tint = sky)
                        }
                    }
                    if (tile == TileId.LIVE) {
                        Box {
                            TextButton({ menu = true }) {
                                Text(title, color = frost)
                                Icon(icons.ArrowDropDown, "Choose activity", tint = frost)
                            }
                            DropdownMenu(menu, { menu = false }) {
                                LiveCard.entries.forEach { choice ->
                                    DropdownMenuItem({ Text(choice.title) }, {
                                        editor.draft = layout.copy(pins = layout.pins + tile, live = choice)
                                        editor.frozen = choice
                                        menu = false
                                    }, leadingIcon = { Icon(icons.PushPin, null) })
                                }
                            }
                        }
                    } else Text(title, Modifier.weight(1f, fill = false).padding(horizontal = 8.dp), maxLines = 1)
                    FilledIconToggleButton(pinned, {
                        editor.draft = layout.pin(tile, current)
                    }, colors = IconButtonDefaults.filledIconToggleButtonColors(
                        containerColor = frost.copy(.14f), contentColor = frost,
                        checkedContainerColor = mint, checkedContentColor = ink)) {
                        Icon(icons.PushPin, if (pinned) "Unpin $title" else "Pin $title")
                    }
                }
                if (layout.order.size > 1) {
                    FilledIconButton({ editor.draft = layout.withTile(tile, false) },
                        Modifier.align(Alignment.TopCenter).padding(12.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = ink, contentColor = frost)) {
                        Icon(icons.Close, "Remove $label")
                    }
                }
                val anchor = when {
                    left && up -> Alignment.TopStart
                    up -> Alignment.TopEnd
                    left -> Alignment.BottomStart
                    else -> Alignment.BottomEnd
                }
                Box(Modifier.align(anchor).padding(9.dp).size(48.dp).background(mint,CircleShape)
                    .semantics { contentDescription = "Resize $label" }
                    .pointerInput(tile, left, up) {
                        var total = Offset.Zero
                        var initial = resizeFromHere
                        detectDragGestures(onDragStart = { total = Offset.Zero; initial = resizeFromHere }) { point, amount ->
                            point.consume()
                            total += amount
                            editor.resized = true
                            editor.draft = initial(total)
                        }
                    }, contentAlignment = Alignment.Center) {
                    Icon(icons.OpenInFull, null, Modifier.graphicsLayer { scaleX = if (left == up) -1f else 1f }, tint = ink)
                }
            }
        }
    }
}
