package app.lekker.client.plan.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lekker.plan.MealDto
import kotlinx.coroutines.flow.collectLatest
import kotlinx.datetime.LocalDate

/**
 * Dragging a meal onto another day. It's pressed and held first, so a swipe still scrolls the page.
 * Holding it near the top or bottom scrolls, to reach days that aren't on screen.
 */
@Stable
class DragToDay {
    var meal by mutableStateOf<MealDto?>(null)
        private set
    var width by mutableStateOf(0)
        private set

    /** Where the finger is, and where in the meal it took hold. */
    private var finger by mutableStateOf(Offset.Zero)
    private var grip by mutableStateOf(Offset.Zero)

    private val days = mutableStateMapOf<LocalDate, Rect>()
    internal var page by mutableStateOf(Rect.Zero)

    /** The day under the finger. */
    val over: LocalDate? by derivedStateOf { if (meal == null) null else days.entries.find { finger in it.value }?.key }

    /** Where the meal's top left corner is on the page. */
    val position: Offset get() = finger - grip - page.topLeft

    internal fun start(meal: MealDto, row: LayoutCoordinates, at: Offset) {
        grip = at
        finger = row.localToRoot(at)
        width = row.size.width
        this.meal = meal
    }

    internal fun move(to: Offset) {
        finger = to
    }

    /** Lets go. Returns the day it was over. */
    internal fun end(): LocalDate? = over.also { meal = null }

    internal fun place(day: LocalDate, bounds: Rect) {
        days[day] = bounds
    }

    internal fun remove(day: LocalDate) {
        days.remove(day)
    }

    /** How far to scroll this frame: faster nearer the edge. */
    internal fun scrollSpeed(edge: Float): Float = when {
        finger.y < page.top + edge -> finger.y - page.top - edge
        finger.y > page.bottom - edge -> finger.y - page.bottom + edge
        else -> 0f
    } / 6
}

private val EDGE: Dp = 80.dp

/** [scroll] is the page that holds the days. */
@Composable
fun rememberDragToDay(scroll: ScrollState): DragToDay {
    val drag = remember { DragToDay() }
    val edge = with(LocalDensity.current) { EDGE.toPx() }
    LaunchedEffect(drag, edge) {
        snapshotFlow { drag.meal != null && drag.scrollSpeed(edge) != 0f }.collectLatest { atEdge ->
            while (atEdge) {
                withFrameNanos { }
                scroll.scrollBy(drag.scrollSpeed(edge))
            }
        }
    }
    return drag
}

/** The part of the screen a meal is dragged around. */
fun Modifier.dragPage(drag: DragToDay) = onGloballyPositioned { drag.page = it.boundsInRoot() }

/** Somewhere to drop a meal. */
fun Modifier.dropDay(drag: DragToDay, day: LocalDate) = onGloballyPositioned {
    val at = it.positionInRoot()
    drag.place(day, Rect(at.x, at.y, at.x + it.size.width, at.y + it.size.height))
}

/** Lets [meal] be picked up. */
fun Modifier.draggableMeal(drag: DragToDay, meal: MealDto, onDrop: (LocalDate) -> Unit) = composed {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(meal)
    val drop by rememberUpdatedState(onDrop)
    val row = remember { arrayOfNulls<LayoutCoordinates>(1) }
    onGloballyPositioned { row[0] = it }.pointerInput(drag) {
        detectDragGesturesAfterLongPress(
            onDragStart = { at ->
                row[0]?.let { drag.start(current, it, at) }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onDragEnd = { drag.end()?.let(drop) },
            onDragCancel = { drag.end() },
        ) { change, _ ->
            change.consume()
            row[0]?.takeIf { it.isAttached }?.let { drag.move(it.localToRoot(change.position)) }
        }
    }
}
