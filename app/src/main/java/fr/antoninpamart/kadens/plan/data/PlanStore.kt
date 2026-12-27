package fr.antoninpamart.kadens.plan.data

import fr.antoninpamart.kadens.plan.model.PlanBook
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Les plans, dans un fichier JSON du téléphone. Ils ne partent pas encore vers le compte Kadens. */
class PlanStore(private val file: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        classDiscriminator = "kind"
    }

    fun load(): PlanBook {
        if (!file.exists()) return PlanBook()

        return try {
            json.decodeFromJsonElement<PlanBook>(upgrade(json.parseToJsonElement(file.readText())))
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

private val OLD_RUN_TITLES = mapOf(
    "easy" to "Footing",
    "long" to "Sortie longue",
    "intervals" to "Fractionné",
    "threshold" to "Seuil",
    "hills" to "Côtes",
)

/**
 * Une course tenait d'abord en un type et des kilomètres, absents du fichier quand
 * ils valaient « footing » et 8 km. Elle devient une séance nommée d'une étape.
 */
private fun upgrade(element: JsonElement): JsonElement = when (element) {
    is JsonArray -> JsonArray(element.map(::upgrade))
    is JsonObject if element["kind"] == JsonPrimitive("run") && "blocks" !in element -> buildJsonObject {
        put("kind", "run")
        element["id"]?.let { put("id", it) }
        put("title", OLD_RUN_TITLES[element["type"]?.jsonPrimitive?.content ?: "easy"] ?: "Course")
        val meters = Math.round((element["km"]?.jsonPrimitive?.doubleOrNull ?: 8.0) * 1000)
        put("blocks", buildJsonArray {
            add(buildJsonObject {
                put("steps", buildJsonArray { add(buildJsonObject { put("meters", meters) }) })
            })
        })
    }
    is JsonObject -> JsonObject(element.mapValues { upgrade(it.value) })
    else -> element
}
