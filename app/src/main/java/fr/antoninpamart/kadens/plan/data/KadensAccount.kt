package fr.antoninpamart.kadens.plan.data

import fr.antoninpamart.kadens.plan.model.Exercise
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.SavedSession
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
data class Login(val server: String, val email: String, val token: String)

/**
 * Le compte Kadens : la connexion, les échanges, et la dernière réponse de
 * `/api/planning`, gardée pour que l'app marche hors réseau.
 *
 * `private` ne doit pas partir dans la sauvegarde du téléphone : il porte le jeton.
 */
class KadensAccount(private: File, private val files: File) : KadensApi {
    private val json = Json { ignoreUnknownKeys = true }
    private val loginFile = File(private, "login.json")

    fun login(): Login? = read(loginFile) { json.decodeFromString<Login>(it) }

    fun savedPlanning(athlete: Int? = null): Planning? = read(planningFile(athlete), ::parsePlanning)

    /** Quand la bibliothèque a été relue pour la dernière fois, en millisecondes. */
    fun syncedAt(): Long? = planningFile(null).lastModified().takeIf { it > 0 }

    private fun planningFile(athlete: Int?) = File(files, if (athlete == null) "planning.json" else "planning-$athlete.json")

    @Throws(IOException::class)
    fun connect(server: String, email: String, password: String, device: String): Login {
        val address = server.trim().trimEnd('/')
        val body = json.encodeToString(mapOf("email" to email.trim(), "password" to password, "deviceName" to device.take(100)))
        val (status, bytes) = call("POST", "$address/api/auth/login", body = body)
        when (status) {
            201 -> Unit
            401 -> throw KadensException("Adresse ou mot de passe incorrect.")
            429 -> throw KadensException("Trop d'essais. Attends une minute.")
            else -> throw KadensException("Connexion refusée (erreur $status).")
        }

        return Login(address, email.trim(), json.decodeFromString<Token>(bytes.decodeToString()).token)
            .also { loginFile.writeText(json.encodeToString(it)) }
    }

    /** La bibliothèque reste : les plans s'appuient dessus. */
    fun disconnect() {
        val login = login() ?: return
        loginFile.delete()
        try {
            call("POST", "${login.server}/api/auth/logout", body = "", token = login.token)
        } catch (_: IOException) {
            // Hors réseau, le jeton s'éteint de lui-même au bout de 90 jours.
        }
    }

    override fun planning(athlete: Int?): Planning {
        val text = ask("GET", if (athlete == null) "/api/planning" else "/api/planning?athlete=$athlete").decodeToString()

        return parsePlanning(text).also { planningFile(athlete).writeText(text) }
    }

    override fun plan(id: String): Plan = plan(ask("GET", "/api/plans/$id"))

    override fun putPlan(plan: Plan): Plan = plan(ask("PUT", "/api/plans/${plan.id}", envelope("plan", plan.server?.revision, json.encodeToJsonElement(plan))))

    override fun deletePlan(id: String) = drop("/api/plans/$id")

    override fun schedulePlan(id: String, startsOn: String): Plan = plan(ask("POST", "/api/plans/$id/calendar", json.encodeToString(mapOf("startsOn" to startsOn))))

    override fun clearPlan(id: String): Plan = plan(ask("DELETE", "/api/plans/$id/calendar"))

    override fun sharePlan(id: String, open: Boolean): Plan = plan(ask(if (open) "POST" else "DELETE", "/api/plans/$id/share", if (open) "{}" else null))

    override fun givePlan(id: String, athlete: Int, keep: Boolean) {
        ask("POST", "/api/plans/$id/give", buildJsonObject { put("athlete", athlete); put("keep", keep) }.toString())
    }

    override fun session(id: String): SavedSession = session(ask("GET", "/api/workouts/$id"))

    override fun putSession(saved: SavedSession): SavedSession =
        session(ask("PUT", "/api/workouts/${saved.id}", envelope("session", saved.revision.ifEmpty { null }, json.encodeToJsonElement(saved.session), saved.athlete)))

    override fun deleteSession(id: String) = drop("/api/workouts/$id")

    override fun scheduleSession(id: String, date: String, done: Boolean) {
        ask("POST", "/api/workouts/$id/calendar", buildJsonObject { put("date", date); put("done", done) }.toString())
    }

    override fun shareSession(id: String, open: Boolean): SavedSession = session(ask(if (open) "POST" else "DELETE", "/api/workouts/$id/share", if (open) "{}" else null))

    override fun giveSession(id: String, athlete: Int) {
        ask("POST", "/api/workouts/$id/give", buildJsonObject { put("athlete", athlete) }.toString())
    }

    override fun putExercise(exercise: Exercise) {
        val body = buildJsonObject {
            put("name", exercise.name)
            put("nameEn", exercise.nameEn)
            put("activity", json.encodeToJsonElement(exercise.activity))
            put("targetAreas", json.encodeToJsonElement(exercise.areas))
            put("primaryAreas", json.encodeToJsonElement(exercise.primary))
            put("description", exercise.description)
            put("videoUrl", exercise.videoUrl)
        }
        ask("PUT", "/api/exercises/${exercise.key}", body.toString())
    }

    override fun putExerciseImage(key: String, jpeg: ByteArray) {
        ask("PUT", "/api/exercises/$key/image", buildJsonObject { put("jpeg", Base64.getEncoder().encodeToString(jpeg)) }.toString())
    }

    override fun renewFeed(): String = json.parseToJsonElement(ask("POST", "/api/calendar/feed", "{}").decodeToString()).jsonObject.getValue("feedUrl").jsonPrimitive.content

    override fun exportPlan(id: String): ByteArray = ask("GET", "/api/plans/$id/export")

    override fun exportSession(id: String): ByteArray = ask("GET", "/api/workouts/$id/export")

    private fun plan(bytes: ByteArray): Plan = json.decodeFromString<Plan>(bytes.decodeToString()).copy(changed = false)

    private fun session(bytes: ByteArray): SavedSession = json.decodeFromString<SavedSession>(bytes.decodeToString()).copy(changed = false)

    private fun envelope(name: String, base: String?, content: JsonElement, athlete: Int? = null): String = buildJsonObject {
        put("baseRevision", base)
        if (athlete != null) put("athlete", athlete)
        put(name, content)
    }.toString()

    /** Déjà supprimé ailleurs, c'est supprimé. */
    private fun drop(path: String) {
        try {
            ask("DELETE", path)
        } catch (_: GoneException) {
        } catch (_: ForbiddenException) {
            // Ce n'est plus à nous de le supprimer.
        }
    }

    private fun ask(method: String, path: String, body: String? = null): ByteArray {
        val login = login() ?: throw KadensException("Connecte-toi d'abord.", loggedOut = true)
        val (status, bytes) = call(method, login.server + path, body, login.token)
        when (status) {
            in 200..299 -> return bytes
            401 -> {
                loginFile.delete()
                throw KadensException("Ta connexion a expiré, reconnecte-toi.", loggedOut = true)
            }
            404 -> throw if (path.startsWith("/api/planning")) KadensException("Ce serveur ne connaît pas encore Kadens Plan.") else GoneException()
            409 -> throw ConflictException()
            403 -> throw ForbiddenException()
            422 -> throw RefusedException(problem(bytes) ?: "le site refuse ce contenu.")
            else -> throw KadensException(problem(bytes) ?: "Le serveur a répondu par une erreur ($status).")
        }
    }

    /** Le serveur dit ce qui ne va pas en français (`App\Http\ApiProblem`). */
    private fun problem(bytes: ByteArray): String? = try {
        val problem = json.parseToJsonElement(bytes.decodeToString()).jsonObject
        // Le premier champ fautif en dit plus que « les données sont invalides ».
        val field = (problem["violations"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("message")
        ((field ?: problem["detail"]) as? JsonPrimitive)?.contentOrNull
    } catch (_: Exception) {
        null
    }

    private fun call(method: String, url: String, body: String? = null, token: String? = null): Pair<Int, ByteArray> {
        val connection = try {
            URI(url).toURL().openConnection() as HttpURLConnection
        } catch (_: Exception) {
            throw KadensException("Cette adresse de serveur n'est pas valable.")
        }
        connection.requestMethod = method
        connection.connectTimeout = 10_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")

        try {
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream

            return status to (stream?.use { it.readBytes() } ?: ByteArray(0))
        } finally {
            connection.disconnect()
        }
    }

    private fun <T> read(file: File, parse: (String) -> T): T? = try {
        if (file.exists()) parse(file.readText()) else null
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

@Serializable
private data class Token(val token: String)
