package fr.antoninpamart.kadens.plan.data

import fr.antoninpamart.kadens.plan.model.PlanBook
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.newId
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Le fichier du téléphone : les plans, et ce qui attend d'être envoyé au compte Kadens. */
class PlanStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): PlanBook {
        if (!file.exists()) return PlanBook()

        return try {
            json.decodeFromJsonElement<PlanBook>(upgrade(json.parseToJsonElement(file.readText()))).withLineages()
        } catch (_: SerializationException) {
            setAside()
        } catch (_: IllegalArgumentException) {
            setAside()
        }
    }

    /** Écrit à côté puis remplace d'un coup : une coupure ne laisse jamais un fichier à moitié écrit. */
    @Throws(IOException::class)
    fun save(book: PlanBook) {
        val draft = File(file.path + ".tmp")
        draft.writeText(json.encodeToString(PlanBook.serializer(), book))
        Files.move(draft.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    /** Un fichier illisible est gardé de côté, sinon la prochaine écriture l'effacerait. */
    private fun setAside(): PlanBook {
        Files.move(file.toPath(), File(file.path + ".illisible").toPath(), StandardCopyOption.REPLACE_EXISTING)

        return PlanBook()
    }
}

/** Ce que courait une séance avant que ses étapes n'aient un exercice. */
const val PLAIN_RUN = "course-a-pied-route"

/** Le nom de lignée des séances reprises, le temps de retrouver leurs copies (`withLineages`). */
private const val UNKNOWN = "?"

private val OLD_RUN_TITLES = mapOf(
    "easy" to "Footing",
    "long" to "Sortie longue",
    "intervals" to "Fractionné",
    "threshold" to "Seuil",
    "hills" to "Côtes",
)

/**
 * Jusqu'à la 0.2, une séance était soit de muscu (`exercises`), soit de course
 * (`blocks` d'étapes, ou plus tôt encore un type et des kilomètres). Un champ
 * `kind` les distinguait : c'est lui qui signale un ancien fichier.
 */
private fun upgrade(element: JsonElement): JsonElement = when {
    element is JsonArray -> JsonArray(element.map(::upgrade))
    element !is JsonObject -> element
    "kind" !in element -> JsonObject(element.mapValues { upgrade(it.value) })
    else -> upgradeSession(element)
}

private fun upgradeSession(old: JsonObject): JsonObject = buildJsonObject {
    old["id"]?.let { put("id", it) }
    put("lineage", UNKNOWN)
    val title = old["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
    if (old["kind"] == JsonPrimitive("gym")) {
        put("title", title)
        val exercises = old["exercises"]?.jsonArray.orEmpty().map { upgradeLift(it.jsonObject) }
        if (exercises.isNotEmpty()) put("blocks", JsonArray(listOf(block(exercises))))
    } else if ("blocks" in old) {
        put("title", title)
        put("blocks", JsonArray(old.getValue("blocks").jsonArray.map { it.jsonObject }.map { run ->
            block(run["steps"]?.jsonArray.orEmpty().map { upgradeStep(it.jsonObject) }) {
                run["rounds"]?.let { put("rounds", it) }
                run["role"]?.let { put("role", it) }
            }
        }))
    } else {
        put("title", OLD_RUN_TITLES[old["type"]?.jsonPrimitive?.content ?: "easy"] ?: "Course")
        val meters = Math.round((old["km"]?.jsonPrimitive?.doubleOrNull ?: 8.0) * 1000)
        put("blocks", JsonArray(listOf(block(listOf(upgradeStep(buildJsonObject { put("meters", meters) }))))))
    }
}

private fun block(exercises: List<JsonObject>, more: JsonObjectBuilder.() -> Unit = {}) = buildJsonObject {
    more()
    put("exercises", JsonArray(exercises))
}

/** Les valeurs par défaut n'étaient pas écrites dans le fichier : 3 séries, 10 répétitions. */
private fun upgradeLift(old: JsonObject) = buildJsonObject {
    put("exercise", old.getValue("exerciseKey"))
    put("sets", old["sets"]?.jsonPrimitive?.intOrNull ?: 3)
    val seconds = old["seconds"]?.jsonPrimitive?.intOrNull
    if (seconds == null) {
        put("reps", old["reps"]?.jsonPrimitive?.intOrNull ?: 10)
    } else {
        put("type", "sets_time")
        put("durationSeconds", seconds)
    }
    old["weightKg"]?.let { put("weightKg", it) }
}

private fun upgradeStep(old: JsonObject) = buildJsonObject {
    put("exercise", PLAIN_RUN)
    if (old["meters"]?.jsonPrimitive?.intOrNull != null) {
        put("type", "distance_pace")
        put("distanceMeters", old.getValue("meters"))
    } else {
        put("type", "duration")
        old["seconds"]?.let { put("durationSeconds", it) }
    }
    old["pace"]?.let { put("paceSecondsPerKm", it) }
    old["zone"]?.let { put("zone", it) }
}

/**
 * Rien ne reliait entre elles les copies d'une séance. Elles se reconnaissent à
 * leur titre, ou à leurs exercices quand elles n'en ont pas.
 */
private fun PlanBook.withLineages(): PlanBook {
    if (plans.none { plan -> plan.sessions.any { it.lineage == UNKNOWN } }) return this

    return copy(
        plans = plans.map { plan ->
            val known = mutableMapOf<String, String>()
            fun lineageOf(session: Session): String {
                val sign = session.title.trim().lowercase().ifEmpty { session.exercises.joinToString("+") { it.exerciseKey } }

                return known.getOrPut(sign, ::newId)
            }
            plan.copy(weeks = plan.weeks.map { week ->
                week.copy(days = week.days.map { day -> day.map { if (it.lineage == UNKNOWN) it.copy(lineage = lineageOf(it)) else it } })
            })
        },
    )
}
