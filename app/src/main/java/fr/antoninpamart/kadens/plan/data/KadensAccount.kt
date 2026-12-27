package fr.antoninpamart.kadens.plan.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class Login(val server: String, val email: String, val token: String)

/** Un refus du serveur, déjà dit pour l'utilisateur. */
class KadensException(message: String, val loggedOut: Boolean = false) : IOException(message)

/**
 * Le compte Kadens : la connexion, et la dernière réponse de `/api/planning`,
 * gardée pour que l'app marche hors réseau.
 *
 * `private` ne doit pas partir dans la sauvegarde du téléphone : il porte le jeton.
 */
class KadensAccount(private: File, files: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val loginFile = File(private, "login.json")
    private val planningFile = File(files, "planning.json")

    fun login(): Login? = read(loginFile) { json.decodeFromString<Login>(it) }

    fun planning(): Planning? = read(planningFile, ::parsePlanning)

    /** Quand la bibliothèque a été relue pour la dernière fois, en millisecondes. */
    fun syncedAt(): Long? = planningFile.lastModified().takeIf { it > 0 }

    @Throws(IOException::class)
    fun connect(server: String, email: String, password: String, device: String): Login {
        val address = server.trim().trimEnd('/')
        val body = json.encodeToString(mapOf("email" to email.trim(), "password" to password, "deviceName" to device.take(100)))
        val (status, text) = call("$address/api/auth/login", body = body)
        when (status) {
            201 -> Unit
            401 -> throw KadensException("Adresse ou mot de passe incorrect.")
            429 -> throw KadensException("Trop d'essais. Attends une minute.")
            else -> throw KadensException("Connexion refusée (erreur $status).")
        }

        return Login(address, email.trim(), json.decodeFromString<Token>(text).token)
            .also { loginFile.writeText(json.encodeToString(it)) }
    }

    @Throws(IOException::class)
    fun sync(): Planning {
        val login = login() ?: throw KadensException("Connecte-toi d'abord.", loggedOut = true)
        val (status, text) = call("${login.server}/api/planning", token = login.token)
        when (status) {
            200 -> Unit
            401 -> {
                loginFile.delete()
                throw KadensException("Ta connexion a expiré, reconnecte-toi.", loggedOut = true)
            }
            404 -> throw KadensException("Ce serveur ne connaît pas encore Kadens Plan.")
            else -> throw KadensException("Le serveur a répondu par une erreur ($status).")
        }

        return parsePlanning(text).also { planningFile.writeText(text) }
    }

    /** La bibliothèque reste : les plans s'appuient dessus. */
    fun disconnect() {
        val login = login() ?: return
        loginFile.delete()
        try {
            call("${login.server}/api/auth/logout", body = "", token = login.token)
        } catch (_: IOException) {
            // Hors réseau, le jeton s'éteint de lui-même au bout de 90 jours.
        }
    }

    private fun call(url: String, body: String? = null, token: String? = null): Pair<Int, String> {
        val connection = try {
            URI(url).toURL().openConnection() as HttpURLConnection
        } catch (_: Exception) {
            throw KadensException("Cette adresse de serveur n'est pas valable.")
        }
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")

        try {
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream

            return status to (stream?.bufferedReader()?.use { it.readText() } ?: "")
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
