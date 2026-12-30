package fr.antoninpamart.kadens.plan.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/*
 * Les déplacements dans l'app. Deux gestes seulement :
 * - un écran ouvert par-dessus arrive de la droite et y repart (`Stack`) ;
 * - deux vues de même niveau se tiennent côte à côte (`SideBySide`).
 * Les onglets du bas changent sans animation, c'est voulu. Si le téléphone coupe
 * les animations, tout redevient instantané.
 */

private const val MOVE_MS = 220

/** Part vite, se pose doucement : l'écran répond dès le toucher. */
private val Settle = CubicBezierEasing(.2f, .5f, .2f, 1f)
private val Move = tween<IntOffset>(MOVE_MS, easing = Settle)

/**
 * Des écrans empilés. `depth` : 0 pour le premier, un cran de plus par écran ouvert.
 * `onSettled` : plus rien ne bouge, l'écran quitté n'est plus là.
 */
@Composable
fun <P : Any, S> Stack(place: P, state: S, depth: (P) -> Int, onSettled: () -> Unit, content: @Composable (P, S) -> Unit) {
    val transition = updateTransition(place, "écrans")
    val settled = transition.currentState == place
    LaunchedEffect(place, settled) { if (settled) onSettled() }

    transition.AnimatedContent(
        Modifier.fillMaxSize().clipToBounds(),
        transitionSpec = {
            val from = depth(initialState)
            val to = depth(targetState)
            when {
                to > from -> ContentTransform(slideInHorizontally(Move) { it }, slideOutHorizontally(Move) { -it / 4 }, to.toFloat(), null)
                to < from -> ContentTransform(slideInHorizontally(Move) { -it / 4 }, slideOutHorizontally(Move) { it }, to.toFloat(), null)
                else -> ContentTransform(fadeIn(tween(MOVE_MS)), fadeOut(tween(MOVE_MS)), to.toFloat(), null)
            }
        },
    ) { shown ->
        // Le fond cache l'écran d'en dessous, le trait en marque le bord. Au repos, il est hors champ.
        val edge = Modifier.drawBehind { drawRect(Kadens.BorderStrong, Offset(-1.dp.toPx(), 0f), Size(1.dp.toPx(), size.height)) }
        Box(Modifier.fillMaxSize().then(edge).background(Kadens.Paper)) { Kept(shown, place, state, content) }
    }
}

/** Des vues voisines, la plus grande à droite : les semaines, « Plan » et « Suivi ». */
@Composable
fun <P : Comparable<P>, S> SideBySide(place: P, state: S, modifier: Modifier = Modifier, content: @Composable (P, S) -> Unit) = AnimatedContent(
    place, modifier.fillMaxWidth(),
    transitionSpec = {
        val side = if (targetState > initialState) 1 else -1
        ContentTransform(slideInHorizontally(Move) { it * side }, slideOutHorizontally(Move) { -it * side }, 0f, null)
    },
    label = "côte à côte",
) { shown -> Box { Kept(shown, place, state, content) } }

/**
 * Ce qui s'en va reste tel qu'on l'a quitté : sa séance ou sa semaine peut déjà ne plus
 * exister. Il ne répond plus au doigt, sinon un double toucher ouvrirait deux écrans.
 */
@Composable
private fun <P, S> Kept(shown: P, place: P, state: S, content: @Composable (P, S) -> Unit) {
    val here = shown == place
    val kept = remember { Kept(state) }
    if (here) kept.state = state
    val focus = LocalFocusManager.current
    // Le clavier se ferme en partant, pas une fois arrivé.
    LaunchedEffect(here) { if (!here) focus.clearFocus() }

    Box(if (here) Modifier else Modifier.deaf()) { content(shown, kept.state) }
}

private class Kept<S>(var state: S)

private fun Modifier.deaf() = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}
