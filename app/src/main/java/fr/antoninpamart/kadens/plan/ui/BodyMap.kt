package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.data.Body
import fr.antoninpamart.kadens.plan.data.BodyPlate
import fr.antoninpamart.kadens.plan.model.TargetArea
import fr.antoninpamart.kadens.plan.model.formatNumber
import fr.antoninpamart.kadens.plan.model.loadIntensity

/**
 * Le bonhomme, de face et de dos. Sa hauteur vient du `modifier`.
 *
 * `onTap` reçoit le muscle touché, ou `null` à côté.
 */
@Composable
fun BodyMap(
    body: Body,
    sets: Map<TargetArea, Double>,
    modifier: Modifier = Modifier,
    selected: TargetArea? = null,
    onTap: ((TargetArea?) -> Unit)? = null,
) {
    val summary = sets.filterValues { it > 0 }.entries.sortedByDescending { it.value }
        .joinToString(", ") { "${it.key.label} ${formatNumber(it.value)}" }

    Row(
        modifier.semantics {
            contentDescription = if (summary.isEmpty()) "Aucun muscle travaillé" else "Séries par muscle : $summary"
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Plate(body.front, sets, selected, onTap)
        Plate(body.back, sets, selected, onTap)
    }
}

@Composable
private fun Plate(plate: BodyPlate, sets: Map<TargetArea, Double>, selected: TargetArea?, onTap: ((TargetArea?) -> Unit)?) {
    val tap by rememberUpdatedState(onTap)
    val touch = if (onTap == null) {
        Modifier
    } else {
        Modifier.pointerInput(plate) {
            detectTapGestures { offset ->
                val scale = size.height / plate.height
                tap?.invoke(plate.hit(offset.x / scale + plate.left, offset.y / scale + plate.top))
            }
        }
    }

    Canvas(Modifier.fillMaxHeight().aspectRatio(plate.width / plate.height, matchHeightConstraintsFirst = true).then(touch)) {
        val scale = size.height / plate.height
        withTransform({
            scale(scale, scale, pivot = Offset.Zero)
            translate(-plate.left, -plate.top)
        }) {
            // Même ordre que le site : le cou passe sous les trapèzes, le contour par-dessus tout.
            val thin = Stroke(width = 0.75.dp.toPx() / scale)
            plate.inert.forEach {
                drawPath(it, Kadens.Surface)
                drawPath(it, Kadens.BorderStrong, style = thin)
            }
            plate.hair.forEach { drawPath(it, Kadens.InkMuted) }
            plate.muscles.forEach {
                drawPath(it.path, tint(sets[it.area] ?: 0.0))
                drawPath(it.path, Kadens.BorderStrong, style = thin)
            }
            drawPath(plate.outline, Kadens.InkSoft, style = Stroke(width = 1.dp.toPx() / scale))
            plate.muscles.filter { it.area == selected }.forEach {
                drawPath(it.path, Kadens.Ink, style = Stroke(width = 1.5.dp.toPx() / scale))
            }
        }
    }
}

/** Les trois teintes du site, mais en continu : chaque série ajoutée doit se voir. */
private fun tint(sets: Double): Color {
    val load = loadIntensity(sets)

    return when {
        load <= 0 -> Kadens.Fill
        load < .5f -> lerp(Kadens.BodyLight, Kadens.BodyMid, load * 2)
        else -> lerp(Kadens.BodyMid, Kadens.BodyFull, load * 2 - 1)
    }
}

/** Le muscle sous le doigt, ou le plus proche dans un petit rayon : un biceps fait quelques millimètres. */
private fun BodyPlate.hit(x: Float, y: Float): TargetArea? {
    for (radius in listOf(0f, 18f, 36f)) {
        for ((dx, dy) in listOf(0f to 0f, 1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) {
            muscles.lastOrNull { it.contains(x + dx * radius, y + dy * radius) }?.let { return it.area }
        }
    }

    return null
}
