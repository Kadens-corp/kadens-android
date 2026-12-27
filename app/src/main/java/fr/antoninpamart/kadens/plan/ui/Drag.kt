package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback

/** Un appui long soulève un élément, qu'on dépose sur une cible. Les positions sont celles de l'écran. */
@Stable
class DragBoard {
    var item by mutableStateOf<Any?>(null)
        internal set
    var finger by mutableStateOf(Offset.Zero)
        internal set
    internal val targets = mutableStateMapOf<Any, Rect>()

    /** La cible sous le doigt. */
    val over: Any? get() = if (item == null) null else targets.entries.firstOrNull { it.value.contains(finger) }?.key

    fun boundsOf(key: Any): Rect? = targets[key]
}

@Composable
fun rememberDragBoard(): DragBoard = remember { DragBoard() }

@Composable
fun Modifier.dropTarget(board: DragBoard, key: Any): Modifier {
    // Une cible qui n'est plus à l'écran ne doit plus rien attraper.
    DisposableEffect(board, key) { onDispose { board.targets.remove(key) } }

    return onGloballyPositioned { board.targets[key] = it.boundsInRoot() }
}

/** `onDrop` reçoit la cible, ou `null` si l'élément est lâché à côté. */
@Composable
fun Modifier.liftable(board: DragBoard, item: Any, onDrop: (Any?) -> Unit): Modifier {
    val drop by rememberUpdatedState(onDrop)
    val haptic = LocalHapticFeedback.current
    val origin = remember { mutableStateOf(Offset.Zero) }

    return onGloballyPositioned { origin.value = it.boundsInRoot().topLeft }.pointerInput(item) {
        detectDragGesturesAfterLongPress(
            onDragStart = {
                board.finger = origin.value + it
                board.item = item
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onDrag = { change, by -> change.consume(); board.finger += by },
            onDragEnd = { val target = board.over; board.item = null; drop(target) },
            onDragCancel = { board.item = null },
        )
    }
}
