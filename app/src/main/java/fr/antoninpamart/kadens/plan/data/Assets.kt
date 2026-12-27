package fr.antoninpamart.kadens.plan.data

import android.content.Context
import android.graphics.Region
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import fr.antoninpamart.kadens.plan.model.Exercise
import fr.antoninpamart.kadens.plan.model.Library
import fr.antoninpamart.kadens.plan.model.TargetArea
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** La bibliothèque d'avant la première connexion. Embarquée par `tools/import-from-kadens.php`, comme les silhouettes. */
fun loadLibrary(context: Context): Library =
    Json.decodeFromString<List<Exercise>>(context.readAsset("exercises.json")).associateBy { it.key }

@Serializable
private data class RawPlate(
    val viewBox: List<Float>,
    val outline: String,
    val hair: List<String>,
    val inert: List<String>,
    val muscles: List<RawMuscle>,
)

@Serializable
private data class RawMuscle(val area: TargetArea, val paths: List<String>)

class MuscleShape(val area: TargetArea, val path: Path) {
    private val region: Region by lazy {
        val android = path.asAndroidPath()
        val box = path.getBounds()
        Region().apply {
            setPath(
                android,
                Region(box.left.toInt() - 1, box.top.toInt() - 1, box.right.toInt() + 1, box.bottom.toInt() + 1),
            )
        }
    }

    fun contains(x: Float, y: Float): Boolean = region.contains(x.toInt(), y.toInt())
}

/** Un corps vu d'un côté, dans le repère de son `viewBox`. */
class BodyPlate(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val outline: Path,
    val hair: List<Path>,
    val inert: List<Path>,
    val muscles: List<MuscleShape>,
)

class Body(val front: BodyPlate, val back: BodyPlate)

/** `silhouette` : `male` ou `female`, comme sur le site. */
fun loadBody(context: Context, silhouette: String): Body {
    val plates = Json.decodeFromString<Map<String, RawPlate>>(context.readAsset("body.json"))

    return Body(plates.getValue("$silhouette-front").build(), plates.getValue("$silhouette-back").build())
}

private fun RawPlate.build() = BodyPlate(
    left = viewBox[0],
    top = viewBox[1],
    width = viewBox[2],
    height = viewBox[3],
    outline = parse(outline),
    hair = hair.map(::parse),
    inert = inert.map(::parse),
    muscles = muscles.map { muscle ->
        MuscleShape(muscle.area, Path().apply { muscle.paths.forEach { addPath(parse(it)) } })
    },
)

private fun parse(data: String): Path = PathParser().parsePathString(data).toPath()

private fun Context.readAsset(name: String): String = assets.open(name).bufferedReader().use { it.readText() }
