package fr.antoninpamart.kadens.plan

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.antoninpamart.kadens.plan.data.ApiSession
import fr.antoninpamart.kadens.plan.data.Body
import fr.antoninpamart.kadens.plan.data.Conflict
import fr.antoninpamart.kadens.plan.data.KadensAccount
import fr.antoninpamart.kadens.plan.data.KadensException
import fr.antoninpamart.kadens.plan.data.OffProgram
import fr.antoninpamart.kadens.plan.data.PlanStore
import fr.antoninpamart.kadens.plan.data.Planning
import fr.antoninpamart.kadens.plan.data.Sync
import fr.antoninpamart.kadens.plan.data.keepBoth
import fr.antoninpamart.kadens.plan.data.keepSite
import fr.antoninpamart.kadens.plan.data.library
import fr.antoninpamart.kadens.plan.data.loadBody
import fr.antoninpamart.kadens.plan.data.loadLibrary
import fr.antoninpamart.kadens.plan.model.*
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/** La bibliothèque de la personne pour qui on planifie : soi, ou l'athlète du plan ouvert. */
class Catalog(
    val library: Library,
    val body: Body,
    val planSessions: List<ApiSession>,
    /** Ce qui a été ajouté à une séance la dernière fois, par lignée. */
    val offProgram: Map<String, List<OffProgram>>,
    val planning: Planning?,
)

data class AccountState(
    val email: String? = null,
    val syncedAt: Long? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val conflicts: List<Conflict> = emptyList(),
)

/** Ce que l'app vient de faire. `before` : de quoi revenir en arrière. */
class Toast(val message: String, val before: PlanBook? = null)

/** Ce qui part vers une autre app. */
sealed interface Outgoing {
    class Link(val title: String, val url: String) : Outgoing
    class Sheet(val file: File) : Outgoing
}

enum class Tab(val label: String) { WEEK("Semaine"), PLAN("Plan entier"), PROGRESS("Progression") }

/** Un écran ouvert par-dessus les onglets. */
sealed interface Route {
    data object Account : Route
    data object Plans : Route
    data object NewPlan : Route
    data object PlanInfo : Route
    data object Library : Route
    data object Schedule : Route
    data class EditSession(val id: String) : Route
    data class SessionInfo(val id: String) : Route

    /** La séance telle qu'elle a eu lieu, en lecture seule. */
    data class FollowSession(val id: String) : Route
    data class EditExercise(val session: String, val planned: String) : Route
    data class PickExercise(val session: String, val block: String?, val replace: String? = null) : Route

    /** `session` : où poser l'exercice une fois créé. */
    data class ExerciseForm(val key: String? = null, val name: String = "", val session: String? = null, val block: String? = null) : Route
}

data class UiState(
    val book: PlanBook = PlanBook(),
    val tab: Tab = Tab.WEEK,
    val week: Int = 0,
    val routes: List<Route> = emptyList(),
    val today: LocalDate = LocalDate.now(),
    /** Le Suivi plutôt que le Plan. */
    val following: Boolean = false,
) {
    val plan: Plan? get() = book.current

    /** Sans dates, un plan n'a rien à suivre. */
    val canFollow: Boolean get() = plan?.server?.startsOn != null

    fun session(id: String): Session? = plan?.findSession(id) ?: book.sessions.firstOrNull { it.id == id }?.session

    fun isSaved(id: String): Boolean = plan?.findSession(id) == null

    /**
     * Pour qui on écrit en ce moment, `null` pour soi. Une séance de la bibliothèque
     * a son propre athlète, pas celui du plan ouvert derrière elle.
     */
    val athlete: Int? get() {
        val edited = routes.firstNotNullOfOrNull { (it as? Route.EditSession)?.id ?: (it as? Route.SessionInfo)?.id }

        return if (edited == null || !isSaved(edited)) plan?.athlete else book.sessions.firstOrNull { it.id == edited }?.athlete
    }
}

@OptIn(FlowPreview::class)
class PlanViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PlanStore(File(app.filesDir, "plans.json"))
    private val kadens = KadensAccount(private = app.noBackupFilesDir, files = app.filesDir)
    private val exchange = Mutex()
    private val sync = Sync(kadens, { _catalog.value?.library.orEmpty() }, { _state.value?.book ?: PlanBook() }, { change -> _state.update { it?.withBook(change(it.book)) } })

    private val _catalog = MutableStateFlow<Catalog?>(null)
    val catalog: StateFlow<Catalog?> = _catalog

    private val _state = MutableStateFlow<UiState?>(null)
    val state: StateFlow<UiState?> = _state

    private val _toast = MutableStateFlow<Toast?>(null)
    val toast: StateFlow<Toast?> = _toast

    private val _account = MutableStateFlow(AccountState())
    val account: StateFlow<AccountState> = _account

    private val _outgoing = MutableStateFlow<Outgoing?>(null)
    val outgoing: StateFlow<Outgoing?> = _outgoing

    init {
        viewModelScope.launch {
            val book = withContext(Dispatchers.IO) {
                _account.value = AccountState(kadens.login()?.email, kadens.syncedAt())
                store.load().also { _catalog.value = buildCatalog(UiState(it)) }
            }
            _state.value = UiState().withBook(book)
            launch {
                _state.filterNotNull().map { it.book }.distinctUntilChanged().drop(1).collectLatest {
                    withContext(Dispatchers.IO) { store.save(it) }
                }
            }
            launch {
                // Un court silence : on n'envoie pas à chaque touche.
                _state.filterNotNull().map { it.book }.distinctUntilChanged().debounce(3_000).collect { if (it.waiting > 0) send() }
            }
            launch {
                _state.filterNotNull().map { it.athlete }.distinctUntilChanged().drop(1).collect { openAthlete(it) }
            }
            if (_account.value.email != null) refresh(quiet = true)
        }
    }

    // --- Le compte ---------------------------------------------------------

    private fun buildCatalog(state: UiState): Catalog {
        val book = state.book
        val athlete = state.athlete
        val app = getApplication<Application>()
        val own = kadens.savedPlanning()
        val theirs = athlete?.let(kadens::savedPlanning)
        val planning = if (athlete == null) own else theirs
        // Le passé d'un athlète pas encore reçu reste vide : celui du coach tromperait.
        val known = planning?.library() ?: own?.library()?.mapValues { (_, one) -> one.copy(timesDone = 0, last = null, best = null) } ?: loadLibrary(app)

        return Catalog(
            known + book.exercises.associate { it.key to it.copy(timesDone = known[it.key]?.timesDone ?: 0, last = known[it.key]?.last, best = known[it.key]?.best) },
            loadBody(app, (planning ?: own)?.bodySilhouette ?: "male"),
            planning?.planSessions.orEmpty(),
            planning?.let { it.sessions + it.planSessions }.orEmpty().filter { it.offProgram.isNotEmpty() }.associate { it.session.lineage to it.offProgram },
            // Les objectifs et les zones sont ceux de l'athlète dont on écrit le plan, jamais ceux du coach.
            if (athlete == null) own else own?.copy(goals = theirs?.goals.orEmpty(), heartRateZones = theirs?.heartRateZones.orEmpty()),
        )
    }

    private fun rebuildCatalog() {
        _state.value?.let { _catalog.value = buildCatalog(it) }
    }

    /** Les charges et les habitudes d'un athlète ne sont relues que quand on ouvre son plan. */
    private fun openAthlete(athlete: Int?) = talkToKadens(quiet = true) {
        withContext(Dispatchers.IO) { rebuildCatalog() }
        if (athlete != null && _account.value.email != null) {
            kadens.planning(athlete)
            rebuildCatalog()
        }
    }

    fun connect(server: String, email: String, password: String) = talkToKadens {
        kadens.connect(server, email, password, "${Build.MODEL} (Kadens Plan)")
        syncAll()
    }

    fun refresh(quiet: Boolean = false) = talkToKadens(quiet) { syncAll() }

    private fun syncAll() {
        val conflicts = sync.all { rebuildCatalog() }
        _state.value?.athlete?.let { kadens.planning(it) }
        rebuildCatalog()
        _account.update { it.copy(conflicts = conflicts) }
        reportRefusals()
    }

    private fun reportRefusals() {
        sync.refused.firstOrNull()?.let { throw KadensException(it) }
    }

    private fun send() {
        if (_account.value.email == null || _account.value.conflicts.isNotEmpty()) return
        talkToKadens(quiet = true) {
            if (_state.value?.book?.exercises?.isNotEmpty() == true) syncAll() else {
                val conflicts = sync.push()
                _account.update { it.copy(conflicts = conflicts) }
                reportRefusals()
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch(Dispatchers.IO) {
            kadens.disconnect()
            _account.value = AccountState(syncedAt = kadens.syncedAt())
        }
    }

    fun solve(conflict: Conflict, keepMine: Boolean, keepSite: Boolean) {
        _account.update { it.copy(conflicts = it.conflicts - conflict) }
        when {
            keepMine && keepSite -> _state.update { it?.withBook(it.book.keepBoth(conflict)) }
            keepSite -> _state.update { it?.withBook(it.book.keepSite(conflict)) }
            else -> talkToKadens { sync.keepMine(conflict)?.let { again -> _account.update { it.copy(conflicts = it.conflicts + again) } } }
        }
    }

    /** `quiet` : une panne de réseau pendant un envoi automatique n'est pas une erreur à montrer. */
    private fun talkToKadens(quiet: Boolean = false, ask: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            exchange.withLock {
                _account.update { it.copy(busy = true, error = null) }
                val error = try {
                    ask()
                    null
                } catch (refused: KadensException) {
                    refused.message
                } catch (_: IOException) {
                    if (quiet) null else "Kadens est injoignable. Tes plans restent sur le téléphone et partiront plus tard."
                } catch (_: SerializationException) {
                    "Réponse illisible : l'app ou le site n'est pas à jour."
                }
                _account.update { it.copy(email = kadens.login()?.email, syncedAt = kadens.syncedAt(), busy = false, error = error) }
                if (error != null && !quiet) _toast.value = Toast(error)
            }
        }
    }

    // --- Partager, exporter, placer ----------------------------------------

    /** Ce que le site fait sur un plan exige qu'il y soit, et à jour. */
    private fun onSite(done: String?, ask: (Plan) -> Unit) = talkToKadens {
        val conflicts = sync.push()
        if (conflicts.isNotEmpty()) {
            _account.update { it.copy(conflicts = conflicts) }
            throw KadensException("Ce plan a changé sur le site. Choisis d'abord quelle version garder.")
        }
        reportRefusals()
        ask(_state.value?.plan ?: return@talkToKadens)
        if (done != null) _toast.value = Toast(done)
    }

    private fun receive(plan: Plan) = _state.update { state ->
        state?.withBook(state.book.copy(plans = state.book.plans.map { if (it.id == plan.id && !it.changed) plan else it }))
    }

    fun schedule(startsOn: String, message: String) = onSite(message) { receive(kadens.schedulePlan(it.id, startsOn)) }

    fun clearCalendar() = onSite("Plan retiré du calendrier") { receive(kadens.clearPlan(it.id)) }

    /** `weeks` : ne montrer que celles-ci, comptées à partir de 0. `null` : tout le plan. */
    fun sharePlan(weeks: IntRange? = null) = onSite(null) { plan ->
        val shared = if (plan.server?.shareUrl != null) plan else kadens.sharePlan(plan.id, open = true).also(::receive)
        _outgoing.value = shared.server?.shareUrl?.let { Outgoing.Link(plan.name, shareLink(it, weeks)) }
    }

    fun unsharePlan() = onSite("Le lien ne marche plus") { receive(kadens.sharePlan(it.id, open = false)) }

    fun exportPlan() = onSite(null) { _outgoing.value = Outgoing.Sheet(sheet(it.name, kadens.exportPlan(it.id))) }

    fun givePlan(athlete: Int, name: String, keep: Boolean) = onSite(if (keep) "Plan copié chez $name" else "Plan donné à $name") {
        kadens.givePlan(it.id, athlete, keep)
        syncAll()
    }

    private fun onSaved(id: String, done: String?, ask: (SavedSession) -> Unit) = talkToKadens {
        sync.push()
        ask(_state.value?.book?.sessions?.firstOrNull { it.id == id } ?: return@talkToKadens)
        if (done != null) _toast.value = Toast(done)
    }

    private fun receive(saved: SavedSession) = _state.update { state ->
        state?.withBook(state.book.copy(sessions = state.book.sessions.map { if (it.id == saved.id && !it.changed) it.copy(revision = saved.revision, shareUrl = saved.shareUrl) else it }))
    }

    fun shareSession(id: String) = onSaved(id, null) { saved ->
        val shared = if (saved.shareUrl != null) saved else kadens.shareSession(id, open = true).also(::receive)
        _outgoing.value = shared.shareUrl?.let { Outgoing.Link(saved.session.title, it) }
    }

    fun unshareSession(id: String) = onSaved(id, "Le lien ne marche plus") { receive(kadens.shareSession(id, open = false)) }

    fun exportSession(id: String) = onSaved(id, null) { _outgoing.value = Outgoing.Sheet(sheet(it.session.title, kadens.exportSession(id))) }

    fun giveSession(id: String, athlete: Int, name: String) = onSaved(id, "Séance copiée chez $name") {
        kadens.giveSession(id, athlete)
        syncAll()
    }

    fun scheduleSession(id: String, date: String, done: Boolean, message: String) = onSaved(id, message) { kadens.scheduleSession(id, date, done) }

    fun openFeed() = talkToKadens {
        val url = _catalog.value?.planning?.feedUrl ?: kadens.renewFeed().also { kadens.planning(); rebuildCatalog() }
        _outgoing.value = Outgoing.Link("Mon calendrier Kadens", url)
    }

    fun renewFeed() = talkToKadens {
        kadens.renewFeed()
        kadens.planning()
        rebuildCatalog()
        _toast.value = Toast("Nouveau lien créé, l'ancien ne marche plus")
    }

    private fun sheet(name: String, bytes: ByteArray): File {
        val folder = File(getApplication<Application>().cacheDir, "exports").apply { deleteRecursively(); mkdirs() }

        return File(folder, "${name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "kadens" }}.xlsx").apply { writeBytes(bytes) }
    }

    fun sent() {
        _outgoing.value = null
    }

    // --- Se déplacer dans l'app --------------------------------------------

    /** L'app revient devant : le jour a pu changer, et une séance être faite dans Kadens Live. */
    fun wake() {
        val before = _state.value ?: return
        val today = LocalDate.now()
        if (today != before.today) _state.update { state ->
            val next = state?.copy(today = today)
            if (next?.routes?.isEmpty() == true) next.atOpening() else next
        }
        val account = _account.value
        if (account.email != null && !account.busy && System.currentTimeMillis() - (account.syncedAt ?: 0) > FRESH_FOR) refresh(quiet = true)
    }

    fun open(route: Route) = _state.update { it?.copy(routes = it.routes + route) }

    fun openTab(tab: Tab) = _state.update { it?.copy(tab = tab, routes = emptyList()) }

    fun openWeek(week: Int, tab: Tab = Tab.WEEK) = _state.update { it?.copy(week = week, tab = tab) }

    /** Même déjà ouvert, un plan se rouvre sur la semaine en cours. */
    fun openPlan(id: String) = _state.update { state ->
        state?.withBook(state.book.copy(currentId = id))?.atOpening()?.copy(tab = Tab.WEEK, routes = emptyList())
    }

    fun follow(on: Boolean) = _state.update { it?.copy(following = on) }

    /** Une séance de plan refermée vide n'a jamais existé. */
    fun back() = _state.update { state ->
        val closed = state?.routes?.lastOrNull() ?: return@update state
        val next = state.copy(routes = state.routes.dropLast(1))
        val session = (closed as? Route.EditSession)?.let { state.session(it.id) }
        when {
            session == null || !session.isDraft -> next
            state.isSaved(session.id) -> next.withBook(next.book.withoutSession(session.id))
            else -> next.withPlan { plan -> plan.updateWeek(plan.weekOf(session.id)) { it.removeSession(session.id) } }
        }
    }

    // --- Le plan -----------------------------------------------------------

    fun createPlan(name: String, weeks: Int, athlete: Int? = null) = _state.update { state ->
        val plan = Plan(name.trim(), List(weeks) { Week() }, athlete = athlete)
        state?.withBook(state.book.copy(plans = state.book.plans + plan, currentId = plan.id))?.copy(week = 0, tab = Tab.WEEK, routes = emptyList())
    }

    fun changePlan(message: String? = null, change: (Plan) -> Plan) {
        if (message != null) remember(message)
        _state.update { it?.withPlan(change) }
    }

    fun duplicatePlan() = _state.update { state ->
        val copy = state?.plan?.let { it.duplicate("${it.name} (copie)") } ?: return@update state
        _toast.value = Toast("Plan dupliqué")
        state.withBook(state.book.copy(plans = state.book.plans + copy, currentId = copy.id)).copy(routes = emptyList(), week = 0)
    }

    fun deletePlan() {
        remember("Plan supprimé")
        _state.update { state ->
            val plan = state?.plan ?: return@update state
            state.withBook(
                state.book.copy(
                    plans = state.book.plans - plan,
                    currentId = null,
                    deletedPlans = if (plan.server == null) state.book.deletedPlans else state.book.deletedPlans + plan.id,
                ),
            ).copy(routes = emptyList())
        }
    }

    // --- Les séances -------------------------------------------------------

    fun addSession(session: Session, days: Collection<Int>, open: Boolean) {
        val copies = days.map { it to if (it == days.first()) session else session.duplicate() }
        if (!open) {
            val title = sessionTitle(session, _catalog.value?.library.orEmpty())
            remember("$title ajoutée ${days.joinToString(", ") { fr.antoninpamart.kadens.plan.ui.DAY_NAMES[it] }}")
        }
        _state.update { state ->
            state?.withPlan { plan -> plan.updateWeek(state.week) { week -> copies.fold(week) { w, (day, copy) -> w.addSession(day, copy) } } }
        }
        if (open) open(Route.EditSession(session.id))
    }

    /** La séance d'un plan, ou celle de la bibliothèque. */
    fun changeSession(id: String, message: String? = null, change: (Session) -> Session) {
        if (message != null) remember(message)
        _state.update { state ->
            when {
                state == null -> null
                state.isSaved(id) -> state.withBook(state.book.copy(sessions = state.book.sessions.map { if (it.id == id) it.copy(session = change(it.session), changed = true) else it }))
                else -> state.withPlan { plan -> plan.updateWeek(plan.weekOf(id)) { week -> week.replaceSession(change(week.findSession(id)!!)) } }
            }
        }
    }

    fun changeExercise(session: String, planned: String, change: (Planned) -> Planned) = changeSession(session) { it.updateExercise(planned, change) }

    fun removeExercise(session: String, planned: Planned) {
        val name = _catalog.value?.library?.get(planned.exerciseKey)?.name ?: "Exercice"
        changeSession(session, "$name : retiré") { it.removeExercise(planned.id) }
    }

    fun deleteSession(id: String) {
        remember("Séance supprimée")
        _state.update { state ->
            state ?: return@update null
            val saved = state.book.sessions.firstOrNull { it.id == id }.takeIf { state.isSaved(id) }
            val next = if (saved == null) {
                state.withPlan { plan -> plan.copy(weeks = plan.weeks.map { it.removeSession(id) }) }
            } else {
                state.withBook(state.book.withoutSession(id))
            }
            next.copy(routes = next.routes.filterNot { it is Route.EditSession || it is Route.SessionInfo || it is Route.FollowSession })
        }
    }

    fun createSaved(session: Session = Session(), athlete: Int? = null) {
        _state.update { it?.withBook(it.book.copy(sessions = it.book.sessions + SavedSession(session, athlete = athlete))) }
        open(Route.EditSession(session.id))
    }

    /** Une séance de bibliothèque garde sa copie identique, sous un autre nom. */
    fun duplicateSaved(id: String) {
        val saved = _state.value?.book?.sessions?.firstOrNull { it.id == id } ?: return
        val copy = saved.session.duplicate().let { it.copy(lineage = it.id, title = "${it.title} (copie)") }
        _state.update { it?.copy(routes = it.routes.filterNot { route -> route is Route.EditSession || route is Route.SessionInfo }) }
        createSaved(copy, saved.athlete)
    }

    /** Range une séance du plan dans la bibliothèque, pour la reprendre ailleurs. */
    fun saveToLibrary(session: Session) {
        val title = sessionTitle(session, _catalog.value?.library.orEmpty())
        val copy = session.duplicate().let { it.copy(lineage = it.id, title = title, note = "") }
        _state.update { it?.withBook(it.book.copy(sessions = it.book.sessions + SavedSession(copy, athlete = it.plan?.athlete))) }
        _toast.value = Toast("$title rangée dans tes séances")
    }

    // --- Les exercices -----------------------------------------------------

    /**
     * L'exercice tel que le plan le demande cette semaine, sinon tel qu'il a été fait
     * (ou prévu) la dernière fois, sinon avec des valeurs courantes.
     */
    fun plannedLike(key: String): Planned {
        val state = _state.value
        val library = _catalog.value?.library.orEmpty()
        val planned = state?.plan?.let { plan -> plan.weeks.getOrNull(state.week)?.lift(key) ?: plan.latest(state.week, key, library) }
        if (planned != null) return planned.copy(id = newId(), linked = false, notes = "")

        val exercise = library[key]
        val fresh = Planned(key, (exercise?.activity ?: Activity.GYM).defaultEffort()).filled()

        return if (exercise?.last == null || !fresh.type.inSets) fresh else fresh.like(exercise.last)
    }

    fun pickExercises(route: Route.PickExercise, keys: List<String>) {
        changeSession(route.session) { session ->
            if (route.replace == null) session.addExercises(keys.map(::plannedLike), route.block)
            else session.updateExercise(route.replace) { old ->
                val same = _catalog.value?.library.orEmpty().let { it[old.exerciseKey]?.activity == it[keys.first()]?.activity }
                // Remplacer un exercice garde les séries prévues, pas la charge.
                if (same) old.copy(exerciseKey = keys.first(), weightKg = null, detailed = emptyList()) else plannedLike(keys.first()).copy(id = old.id, linked = old.linked)
            }
        }
        back()
    }

    fun saveExercise(route: Route.ExerciseForm, exercise: Exercise, photo: ByteArray?) {
        _state.update { it?.withBook(it.book.copy(exercises = it.book.exercises.filterNot { old -> old.key == exercise.key } + exercise)) }
        viewModelScope.launch(Dispatchers.IO) { rebuildCatalog() }
        back()
        if (route.session != null) {
            changeSession(route.session) { it.addExercises(listOf(Planned(exercise.key, exercise.activity.defaultEffort()).filled()), route.block) }
            // Le choix d'exercice était ouvert dessous : il a trouvé.
            if (_state.value?.routes?.lastOrNull() is Route.PickExercise) back()
        }
        if (photo != null) talkToKadens {
            syncAll()
            kadens.putExerciseImage(exercise.key, photo)
            syncAll()
        }
    }

    // --- Annuler -----------------------------------------------------------

    private fun remember(message: String) {
        _toast.value = _state.value?.let { Toast(message, it.book) }
    }

    /** Le contenu revient en arrière, pas ce que le serveur a dit entre-temps. */
    fun undo(toast: Toast) {
        val before = toast.before ?: return
        _state.update { state ->
            state ?: return@update null
            val now = state.book.plans.associateBy { it.id }
            val back = before.plans.map { old ->
                val current = now[old.id]
                if (old == current) old else old.copy(server = current?.server ?: old.server, changed = true)
            }
            val nowSessions = state.book.sessions.associateBy { it.id }
            val sessions = before.sessions.map { old ->
                val current = nowSessions[old.id]
                if (old == current) old else old.copy(revision = current?.revision ?: old.revision, changed = true)
            }
            val restored = state.book.copy(
                plans = back + state.book.plans.filter { plan -> back.none { it.id == plan.id } },
                sessions = sessions + state.book.sessions.filter { saved -> sessions.none { it.id == saved.id } },
                currentId = before.currentId,
                deletedPlans = state.book.deletedPlans.filter { id -> back.none { it.id == id } },
                deletedSessions = state.book.deletedSessions.filter { id -> sessions.none { it.id == id } },
            )
            // On reste où l'on est, sauf si ce qu'on regardait n'existe plus.
            val undone = state.withBook(restored)
            undone.copy(
                routes = state.routes.takeWhile { route ->
                    when (route) {
                        is Route.EditSession -> undone.session(route.id) != null
                        is Route.SessionInfo -> undone.session(route.id) != null
                        is Route.FollowSession -> undone.session(route.id) != null
                        is Route.EditExercise -> undone.session(route.session)?.exercises.orEmpty().any { it.id == route.planned }
                        else -> true
                    }
                },
            )
        }
        _toast.value = null
    }

    fun toastShown(shown: Toast) {
        _toast.compareAndSet(shown, null)
    }
}

/** Combien de choses attendent d'être envoyées au compte Kadens. */
val PlanBook.waiting: Int
    get() = exercises.size + deletedPlans.size + deletedSessions.size + plans.count { it.changed } + sessions.count { it.changed }

/** En deçà, revenir dans l'app ne relit pas le compte. */
private const val FRESH_FOR = 60_000L

/**
 * Un autre plan s'ouvre sur sa semaine en cours. Le même garde la semaine regardée,
 * sauf si elle vient d'être retirée.
 */
private fun UiState.withBook(book: PlanBook): UiState {
    val next = book.current ?: return copy(book = book, week = 0)

    return if (next.id == plan?.id) copy(book = book, week = week.coerceAtMost(next.weeks.lastIndex)) else copy(book = book).atOpening()
}

/** Un plan commencé s'ouvre sur son suivi, les autres sur ce qu'il reste à écrire. */
private fun UiState.atOpening(): UiState = copy(week = plan?.openingWeek(today) ?: 0, following = plan?.hasStarted(today) == true)

private fun UiState.withPlan(change: (Plan) -> Plan): UiState {
    val plan = plan ?: return this
    val next = change(plan)

    return if (next == plan) this else withBook(book.copy(plans = book.plans.map { if (it.id == plan.id) next.copy(changed = true) else it }))
}
