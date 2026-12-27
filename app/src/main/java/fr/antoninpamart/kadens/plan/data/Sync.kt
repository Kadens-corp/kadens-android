package fr.antoninpamart.kadens.plan.data

import fr.antoninpamart.kadens.plan.model.Library
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.PlanBook
import fr.antoninpamart.kadens.plan.model.SavedSession
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.Week
import fr.antoninpamart.kadens.plan.model.duplicate
import fr.antoninpamart.kadens.plan.model.sessionTitle
import fr.antoninpamart.kadens.plan.model.withoutEmptyBlocks

/** Un plan changé des deux côtés. L'utilisateur choisit : rien n'est écrasé en silence. */
data class Conflict(val planId: String, val site: Plan)

/**
 * Met d'accord le téléphone et le compte Kadens. Tout part et revient par
 * identifiant : un envoi rejoué ne crée pas de double.
 *
 * L'utilisateur continue de modifier pendant l'échange : `write` reçoit une
 * fonction à appliquer au classeur du moment, jamais un classeur entier.
 */
class Sync(
    private val api: KadensApi,
    private val library: () -> Library,
    private val read: () -> PlanBook,
    private val write: ((PlanBook) -> PlanBook) -> Unit,
) {
    /** Envoyer, puis recevoir. */
    fun all(received: (Planning) -> Unit): List<Conflict> {
        if (read().hasNumberedExercises) write { it.withStableKeys(api.planning()) }
        val conflicts = push()
        val planning = api.planning()
        received(planning)
        receiveSessions(planning)
        receivePlans(planning)

        return conflicts
    }

    /** Ce que le site a refusé au dernier envoi, et pourquoi. */
    var refused: List<String> = emptyList()
        private set

    /** Seulement envoyer ce qui a changé ici. Les exercices d'abord : un plan envoyé avant eux citerait des inconnus. */
    fun push(): List<Conflict> {
        refused = emptyList()
        for (exercise in read().exercises) {
            // Celui d'un autre est déjà sur le site : il n'y a rien à garder ici.
            attempt(exercise.name) { try { api.putExercise(exercise) } catch (_: ForbiddenException) { } }
                ?: continue
            write { it.copy(exercises = it.exercises - exercise) }
        }
        for (id in read().deletedPlans) {
            api.deletePlan(id)
            write { it.copy(deletedPlans = it.deletedPlans - id) }
        }
        for (id in read().deletedSessions) {
            api.deleteSession(id)
            write { it.copy(deletedSessions = it.deletedSessions - id) }
        }
        for (saved in read().sessions.filter { it.changed && !it.session.isDraft }) attempt(sessionTitle(saved.session, library()), { book -> book.copy(sessions = book.sessions.filter { it.id != saved.id }) }) { pushSession(saved) }

        val conflicts = mutableListOf<Conflict>()
        for (plan in read().plans.filter { it.changed }) attempt(plan.name, { book -> book.copy(plans = book.plans.filter { it.id != plan.id }) }) { pushPlan(plan)?.let(conflicts::add) }

        return conflicts
    }

    /**
     * Un refus ne retient pas le reste de l'envoi. `null` : refusé.
     *
     * `forget` : ce qui est à un athlète qu'on ne suit plus quitte le téléphone. Le
     * garder le laisserait « à envoyer » pour toujours, sans écran où le voir.
     */
    private fun <T> attempt(name: String, forget: ((PlanBook) -> PlanBook)? = null, send: () -> T): T? = try {
        send()
    } catch (no: ForbiddenException) {
        forget?.let(write)
        refused += "« $name » est à un athlète que tu ne suis plus : tes derniers changements ne sont pas partis."
        null
    } catch (no: RefusedException) {
        refused += "« $name » n'est pas parti : ${no.message}"
        null
    }

    private fun receivePlans(planning: Planning) {
        val onSite = planning.plans.associateBy { it.id }
        for (plan in read().plans.filterNot { it.changed }) {
            val ref = onSite[plan.id]
            when {
                ref == null -> write { book -> book.copy(plans = book.plans.filterNot { it.id == plan.id && !it.changed }) }
                // Donné à un athlète, un plan change de propriétaire sans changer de contenu.
                ref.revision != plan.server?.revision || ref.calendarStamp != plan.server.calendarStamp || ref.athlete != plan.athlete -> pull(plan.id)
            }
        }
        val known = read().let { book -> book.plans.map { it.id } + book.deletedPlans }.toSet()
        onSite.keys.filter { it !in known }.forEach(::pull)
    }

    /** Un plan modifié entre-temps ici n'est pas remplacé : il partira au prochain envoi. */
    private fun pull(id: String) {
        val site = try {
            api.plan(id)
        } catch (_: GoneException) {
            return
        }
        write { book ->
            if (book.plans.none { it.id == id }) book.copy(plans = book.plans + site)
            else book.copy(plans = book.plans.map { if (it.id == id && !it.changed) site else it })
        }
    }

    private fun pushPlan(plan: Plan): Conflict? {
        val ready = plan.readyToSend(library())
        val site = try {
            api.putPlan(ready)
        } catch (_: ConflictException) {
            return Conflict(plan.id, api.plan(plan.id))
        } catch (_: GoneException) {
            // Supprimé sur le site, mais modifié ici : le travail d'ici ne se perd pas.
            api.putPlan(ready.copy(server = null))
        }
        write { book ->
            book.copy(plans = book.plans.map { now ->
                // Modifié pendant l'envoi : la suite partira de la nouvelle version du site.
                if (now.id == plan.id) now.copy(server = site.server, changed = now.bare() != plan.bare()).withCalendarOf(site) else now
            })
        }

        return null
    }

    /** Remplace la version du site par celle du téléphone. */
    fun keepMine(conflict: Conflict): Conflict? =
        read().plans.firstOrNull { it.id == conflict.planId }?.let { pushPlan(it.copy(server = conflict.site.server)) }

    private fun receiveSessions(planning: Planning) = write { book ->
        val edited = book.sessions.filter { it.changed }
        val taken = edited.map { it.id }.toSet() + book.deletedSessions
        book.copy(
            sessions = edited + planning.sessions.filter { it.session.id !in taken }
                .map { SavedSession(it.session, it.timesDone, it.athlete, it.revision, it.shareUrl, changed = false) },
        )
    }

    /** La version du téléphone l'emporte ; celle du site, plus récente, est gardée à côté. */
    private fun pushSession(saved: SavedSession) {
        val ready = saved.copy(session = saved.session.readyToSend(library()))
        val site = try {
            api.putSession(ready)
        } catch (_: ConflictException) {
            val other = api.session(saved.id)
            val aside = other.session.duplicate().let { it.copy(lineage = it.id, title = "${it.title} (site)") }
            write { it.copy(sessions = it.sessions + SavedSession(aside, athlete = saved.athlete)) }
            api.putSession(ready.copy(revision = other.revision))
        } catch (_: GoneException) {
            api.putSession(ready.copy(revision = ""))
        }
        write { book ->
            book.copy(sessions = book.sessions.map { now ->
                if (now.id == saved.id) now.copy(revision = site.revision, shareUrl = site.shareUrl, changed = now.session != saved.session) else now
            })
        }
    }
}

fun PlanBook.keepSite(conflict: Conflict): PlanBook = copy(plans = plans.map { if (it.id == conflict.planId) conflict.site else it })

/** Celle du site garde sa place et son calendrier, celle du téléphone devient une copie. */
fun PlanBook.keepBoth(conflict: Conflict): PlanBook = copy(
    plans = plans.flatMap { if (it.id == conflict.planId) listOf(conflict.site, it.duplicate("${it.name} (téléphone)")) else listOf(it) },
)

private val PlanBook.hasNumberedExercises: Boolean
    get() = plans.any { plan -> plan.sessions.any { session -> session.exercises.any { it.exerciseKey.startsWith("id:") } } }

/** Le plan sans son calendrier ni son état d'envoi : ce que l'utilisateur, lui, a écrit. */
private fun Plan.bare(): Plan = mapSessions { it.copy(calendar = null) }.copy(server = null, changed = false)

private fun Plan.withCalendarOf(site: Plan): Plan {
    val calendars = site.sessions.associate { it.id to it.calendar }

    return mapSessions { if (it.id in calendars) it.copy(calendar = calendars[it.id]) else it }
}

private fun Plan.mapSessions(change: (Session) -> Session): Plan = copy(weeks = weeks.map { week -> Week(week.days.map { day -> day.map(change) }) })

/** Le site veut un titre à chaque séance : celui que l'app affiche. */
private fun Session.readyToSend(library: Library): Session = withoutEmptyBlocks().copy(title = sessionTitle(this, library), calendar = null)

private fun Plan.readyToSend(library: Library): Plan = mapSessions { it.readyToSend(library) }
