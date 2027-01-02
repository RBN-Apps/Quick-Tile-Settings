package com.rbn.qtsettings.core.designsystem

import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.theme.AppShapes
import com.rbn.qtsettings.core.designsystem.theme.AppSpacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What one row of a [ReorderableColumn] needs to offer dragging and the accessibility moves. */
class ReorderableItem internal constructor(
    val key: String,
    val isDragged: Boolean,
    val reorderEnabled: Boolean,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
    val onMoveUp: () -> Unit,
    val onMoveDown: () -> Unit,
    val onDragStart: (Float) -> Unit,
    val onDrag: (Float) -> Unit,
    val onDragStopped: () -> Unit,
    val onDragCancelled: () -> Unit,
    /** Measures the row and its window position; put it on the row so drag thresholds fit. */
    val measureModifier: Modifier,
    /** Card shape, lift, shadow and the move animation; put it first on the row. */
    val containerModifier: Modifier,
    internal val rowCenterY: () -> Float
)

/**
 * A grouped list whose rows can be dragged by a handle after a long press. Inside a [SettingsPage]
 * the page scrolls along when a row is dragged to its edge. Rows move while dragging;
 * [onOrderCommitted] gets the new key order on release and may refuse it, which puts the published
 * order back.
 */
@Composable
fun <T> ReorderableColumn(
    items: List<T>,
    key: (T) -> String,
    reorderEnabled: Boolean,
    defaultRowHeight: Dp,
    onOrderCommitted: (List<String>) -> Boolean,
    row: @Composable (item: T, index: Int, reorder: ReorderableItem) -> Unit
) {
    val pageScroll = LocalSettingsPageScroll.current
    val scrollState = pageScroll?.state
    val visualItems = remember { mutableStateListOf<T>().apply { addAll(items) } }
    var draggedKey by remember { mutableStateOf<String?>(null) }
    var liftedKey by remember { mutableStateOf<String?>(null) }
    var draggedOffset by remember { mutableFloatStateOf(0f) }
    var draggedPointerY by remember { mutableFloatStateOf(0f) }
    var autoScrollDirection by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val itemHeightsPx = remember { mutableMapOf<String, Int>() }
    val rowCentersY = remember { mutableMapOf<String, Float>() }
    val animationScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val defaultRowHeightPx = with(density) { defaultRowHeight.toPx() }
    val rowGapPx = with(density) { AppSpacing.groupGap.roundToPx() }
    val autoScrollEdgePx = with(density) { 72.dp.toPx() }
    val autoScrollStepPx = with(density) { 10.dp.toPx() }

    LaunchedEffect(items, draggedKey) {
        if (draggedKey == null && visualItems.toList() != items) {
            visualItems.clear()
            visualItems.addAll(items)
        }
    }

    fun restorePublishedItems() {
        visualItems.clear()
        visualItems.addAll(items)
    }

    fun commitVisualOrder(): Boolean {
        val committed = onOrderCommitted(visualItems.map(key))
        if (!committed) restorePublishedItems()
        return committed
    }

    fun moveItem(itemKey: String, targetIndex: Int): Boolean {
        val fromIndex = visualItems.indexOfFirst { key(it) == itemKey }
        if (fromIndex == -1 || fromIndex == targetIndex || targetIndex !in visualItems.indices) return false
        visualItems.add(targetIndex, visualItems.removeAt(fromIndex))
        return true
    }

    fun applyDragDelta(itemKey: String, delta: Float) {
        if (draggedKey != itemKey) return
        draggedOffset += delta

        var currentIndex = visualItems.indexOfFirst { key(it) == itemKey }
        while (currentIndex in 0 until visualItems.lastIndex) {
            val distance = itemHeightsPx[key(visualItems[currentIndex + 1])]?.toFloat() ?: defaultRowHeightPx
            if (draggedOffset <= distance / 2f) break
            moveItem(itemKey, currentIndex + 1)
            draggedOffset -= distance
            currentIndex += 1
        }
        while (currentIndex > 0) {
            val distance = itemHeightsPx[key(visualItems[currentIndex - 1])]?.toFloat() ?: defaultRowHeightPx
            if (draggedOffset >= -distance / 2f) break
            moveItem(itemKey, currentIndex - 1)
            draggedOffset += distance
            currentIndex -= 1
        }

        val currentHeight = itemHeightsPx[itemKey]?.toFloat() ?: defaultRowHeightPx
        draggedOffset = draggedOffset.coerceIn(-currentHeight, currentHeight)
    }

    fun updateAutoScrollDirection(dragDelta: Float) {
        val viewport = pageScroll?.viewport
        autoScrollDirection = when {
            draggedKey == null || viewport == null || scrollState == null -> 0f
            dragDelta < 0f && draggedPointerY < viewport.top + autoScrollEdgePx &&
                scrollState.canScrollBackward -> -1f
            dragDelta > 0f && draggedPointerY > viewport.bottom - autoScrollEdgePx &&
                scrollState.canScrollForward -> 1f
            else -> 0f
        }
    }

    LaunchedEffect(draggedKey, autoScrollDirection, scrollState) {
        while (scrollState != null && draggedKey != null && autoScrollDirection != 0f) {
            withFrameNanos { }
            val consumed = scrollState.scrollBy(autoScrollDirection * autoScrollStepPx)
            if (abs(consumed) < 0.5f) {
                autoScrollDirection = 0f
                break
            }
            draggedKey?.let { applyDragDelta(it, consumed) }
        }
    }

    LookaheadScope {
        val placementScope = this
        visualItems.forEachIndexed { index, item ->
            val itemKey = key(item)
            key(itemKey) {
                val ownsTranslation = draggedKey == itemKey
                val isLifted = liftedKey == itemKey
                val liftProgress by animateFloatAsState(
                    targetValue = if (isLifted) 1f else 0f,
                    animationSpec = tween(durationMillis = if (isLifted) 100 else 120),
                    label = "reorderLift"
                )
                val draggedContainerColor by animateColorAsState(
                    targetValue = if (isLifted) MaterialTheme.colorScheme.surfaceContainerHigh
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                    animationSpec = tween(durationMillis = if (isLifted) 100 else 120),
                    label = "reorderContainer"
                )
                val dragShape = MaterialTheme.shapes.small
                val containerModifier = Modifier
                    .padding(bottom = AppSpacing.groupGap)
                    .then(if (ownsTranslation) Modifier else Modifier.animateBounds(lookaheadScope = placementScope))
                    .zIndex(if (ownsTranslation || liftProgress > 0.01f) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (ownsTranslation) draggedOffset else 0f
                        scaleX = 1f + (0.006f * liftProgress)
                        scaleY = 1f + (0.006f * liftProgress)
                    }
                    .then(
                        if (ownsTranslation || liftProgress > 0.001f) {
                            Modifier
                                .dropShadow(dragShape) {
                                    radius = 6.dp.toPx()
                                    spread = 0f
                                    color = Color.Black
                                    alpha = 0.14f * liftProgress
                                    offset = Offset(0f, 2.dp.toPx() * liftProgress)
                                }
                                .clip(dragShape)
                                .background(draggedContainerColor)
                        } else {
                            Modifier
                                .clip(AppShapes.groupItem(index, visualItems.size))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        }
                    )
                val measureModifier = Modifier
                    .onSizeChanged { itemHeightsPx[itemKey] = it.height + rowGapPx }
                    .onGloballyPositioned { rowCentersY[itemKey] = it.boundsInWindow().center.y }

                row(item, index, ReorderableItem(
                    key = itemKey,
                    isDragged = isLifted,
                    reorderEnabled = reorderEnabled && visualItems.size > 1,
                    canMoveUp = index > 0,
                    canMoveDown = index < visualItems.lastIndex,
                    onMoveUp = { if (moveItem(itemKey, index - 1)) commitVisualOrder() },
                    onMoveDown = { if (moveItem(itemKey, index + 1)) commitVisualOrder() },
                    onDragStart = { pointerY ->
                        settleJob?.cancel()
                        draggedKey = itemKey
                        liftedKey = itemKey
                        draggedOffset = 0f
                        draggedPointerY = pointerY
                    },
                    onDrag = { dragDelta ->
                        if (draggedKey == itemKey && dragDelta != 0f) {
                            draggedPointerY += dragDelta
                            applyDragDelta(itemKey, dragDelta)
                            updateAutoScrollDirection(dragDelta)
                        }
                    },
                    onDragStopped = {
                        autoScrollDirection = 0f
                        val settlingKey = draggedKey
                        val settlingOffset = draggedOffset
                        if (liftedKey == settlingKey) liftedKey = null
                        settleJob?.cancel()
                        if (settlingKey == null || !commitVisualOrder()) {
                            draggedKey = null
                            draggedOffset = 0f
                        } else {
                            settleJob = animationScope.launch {
                                animate(
                                    initialValue = settlingOffset,
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 160, easing = LinearOutSlowInEasing)
                                ) { value, _ -> if (draggedKey == settlingKey) draggedOffset = value }
                                if (draggedKey == settlingKey) {
                                    draggedOffset = 0f
                                    draggedKey = null
                                }
                            }
                        }
                    },
                    onDragCancelled = {
                        settleJob?.cancel()
                        autoScrollDirection = 0f
                        liftedKey = null
                        draggedKey = null
                        draggedOffset = 0f
                        restorePublishedItems()
                    },
                    measureModifier = measureModifier,
                    containerModifier = containerModifier,
                    rowCenterY = { rowCentersY[itemKey] ?: 0f }
                ))
            }
        }
    }
}

/**
 * The drag handle of a [ReorderableColumn] row: a long press starts the drag, and screen readers
 * get "Move up"/"Move down" actions instead.
 */
@Composable
fun ReorderDragHandle(reorder: ReorderableItem, description: String, modifier: Modifier = Modifier) {
    // A new ReorderableItem arrives on every recomposition, also mid-drag; the gesture must not restart.
    val current by rememberUpdatedState(reorder)
    val moveUpLabel = stringResource(R.string.list_move_up)
    val moveDownLabel = stringResource(R.string.list_move_down)
    val tint by animateColorAsState(
        targetValue = if (reorder.isDragged) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 120),
        label = "reorderHandle"
    )
    Icon(
        imageVector = Icons.Filled.DragHandle,
        contentDescription = null,
        tint = tint,
        modifier = modifier
            .size(48.dp)
            .semantics {
                contentDescription = description
                customActions = buildList {
                    if (reorder.canMoveUp) add(CustomAccessibilityAction(moveUpLabel) { reorder.onMoveUp(); true })
                    if (reorder.canMoveDown) add(CustomAccessibilityAction(moveDownLabel) { reorder.onMoveDown(); true })
                }
            }
            .pointerInput(reorder.key) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { current.onDragStart(current.rowCenterY()) },
                    onDragEnd = { current.onDragStopped() },
                    onDragCancel = { current.onDragCancelled() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        current.onDrag(dragAmount.y)
                    }
                )
            }
            .padding(12.dp)
    )
}
