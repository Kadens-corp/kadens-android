package fr.antoninpamart.kadens.plan

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.antoninpamart.kadens.plan.data.Body
import fr.antoninpamart.kadens.plan.data.KadensAccount
import fr.antoninpamart.kadens.plan.data.KadensException
import fr.antoninpamart.kadens.plan.data.PlanStore
import fr.antoninpamart.kadens.plan.data.Planning
import fr.antoninpamart.kadens.plan.data.SavedSession
import fr.antoninpamart.kadens.plan.data.library
import fr.antoninpamart.kadens.plan.data.loadBody
import fr.antoninpamart.kadens.plan.data.loadLibrary
import fr.antoninpamart.kadens.plan.data.savedSessions
import fr.antoninpamart.kadens.plan.model.GymSession
import fr.antoninpamart.kadens.plan.model.Library
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.PlanBook
import fr.antoninpamart.kadens.plan.model.PlannedExercise
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.Week
import fr.antoninpamart.kadens.plan.model.addSession
import fr.antoninpamart.kadens.plan.model.copySession
import fr.antoninpamart.kadens.plan.model.findSession
import fr.antoninpamart.kadens.plan.model.lift
import fr.antoninpamart.kadens.plan.model.liftBefore
import fr.antoninpamart.kadens.plan.model.like
import fr.antoninpamart.kadens.plan.model.moveSession
import fr.antoninpamart.kadens.plan.model.removeSession
import fr.antoninpamart.kadens.plan.model.repeatWeek
import fr.antoninpamart.kadens.plan.model.replaceSession
import fr.antoninpamart.kadens.plan.model.updateWeek
import fr.antoninpamart.kadens.plan.ui.DAY_NAMES
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/** `saved` : les séances du compte Kadens, vide avant la première connexion. */
class Catalog(val library: Library, val body: Body, val saved: List<SavedSession>)

data class AccountState(
    val email: String? = null,
    val syncedAt: Long? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

/** Un geste qui efface quelque chose, et de quoi revenir en arrière. */
class Undo(val message: String, val before: PlanBook)

data class UiState(
    val book: PlanBook = PlanBook(),
    val week: Int = 0,
    val day: Int = 0,
    val editing: String? = null,
)

class PlanViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PlanStore(File(app.filesDir, "plans.json"))
    private val kadens = KadensAccount(private = app.noBackupFilesDir, files = app.filesDir)

    private val _catalog = MutableStateFlow<Catalog?>(null)
    val catalog: StateFlow<Catalog?> = _catalog

    private val _state = MutableStateFlow<UiState?>(null)
    val state: StateFlow<UiState?> = _state

    private val _undo = MutableStateFlow<Undo?>(null)
    val undo: StateFlow<Undo?> = _undo

    private val _account = MutableStateFlow(AccountState())
    val account: StateFlow<AccountState> = _account

    init {
        viewModelScope.launch {
            val (catalog, book) = withContext(Dispatchers.IO) {
                _account.value = AccountState(kadens.login()?.email, kadens.syncedAt())
                buildCatalog(kadens.planning()) to store.load()
            }
            _catalog.value = catalog
            if (_account.value.email != null) refresh()
            _state.value = UiState(book)

            _state.filterNotNull().drop(1).collectLatest { state ->
                withContext(Dispatchers.IO) { store.save(state.book) }
            }
        }
    }

    private fun buildCatalog(planning: Planning?): Catalog {
        val app = getApplication<Application>()

        return Catalog(
            planning?.library() ?: loadLibrary(app),
            loadBody(app, planning?.bodySilhouette ?: "male"),
            planning?.savedSessions().orEmpty(),
        )
    }

    fun connect(server: String, email: String, password: String) = talkToKadens {
        kadens.connect(server, email, password, "${Build.MODEL} (Kadens Plan)")
        kadens.sync()
    }

    fun refresh() = talkToKadens { kadens.sync() }

    fun disconnect() {
        viewModelScope.launch(Dispatchers.IO) {
            kadens.disconnect()
            _account.value = AccountState(syncedAt = kadens.syncedAt())
        }
    }

    private fun talkToKadens(ask: () -> Planning) {
        if (_account.value.busy) return
        _account.update { it.copy(busy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val error = try {
                _catalog.value = buildCatalog(ask())
                null
            } catch (refused: KadensException) {
                refused.message
            } catch (_: IOException) {
                "Kadens est injoignable. Tes dernières données restent disponibles."
            } catch (_: SerializationException) {
                "Réponse illisible : l'app ou le site n'est pas à jour."
            }
            _account.value = AccountState(kadens.login()?.email, kadens.syncedAt(), error = error)
        }
    }

    fun createPlan(name: String, weeks: Int) = _state.update { state ->
        val plan = Plan(name = name.trim(), weeks = List(weeks) { Week() })
        state?.copy(
            book = PlanBook(state.book.plans + plan, plan.id),
            week = 0,
            day = 0,
            editing = null,
        )
    }

    fun openPlan(id: String) = _state.update { it?.copy(book = it.book.copy(currentId = id), week = 0, day = 0) }

    fun openWeek(week: Int) = _state.update { it?.copy(week = week) }

    fun openDay(day: Int) = _state.update { it?.copy(day = day) }

    fun addSession(session: Session) {
        changeWeek { state, week -> week.addSession(state.day, session) }
        edit(session.id)
    }

    fun edit(id: String) = _state.update { it?.copy(editing = id) }

    /** Une séance de muscu refermée sans exercice n'a jamais existé. */
    fun closeEditor() = _state.update { state ->
        val id = state?.editing ?: return@update state
        val session = state.book.current?.weeks?.getOrNull(state.week)?.findSession(id)
        val closed = state.copy(editing = null)
        if (session is GymSession && session.exercises.isEmpty()) {
            closed.withWeek { it.removeSession(id) }
        } else {
            closed
        }
    }

    fun replace(session: Session) = changeWeek { _, week -> week.replaceSession(session) }

    fun move(id: String, day: Int) {
        changeWeek { _, week -> week.moveSession(id, day) }
        openDay(day)
    }

    fun copyTo(id: String, days: List<Int>) {
        rememberFor("Séance ajoutée ${days.sorted().joinToString(" et ") { DAY_NAMES[it].lowercase() }}")
        changeWeek { _, week -> week.copySession(id, days) }
    }

    fun delete(id: String) {
        rememberFor("Séance supprimée")
        _state.update { it?.copy(editing = null)?.withWeek { week -> week.removeSession(id) } }
    }

    fun repeatWeek(count: Int) {
        val week = _state.value?.week ?: return
        rememberFor(if (count == 1) "Semaine ${week + 1} recopiée" else "Semaine ${week + 1} recopiée $count fois")
        _state.update { state -> state?.withPlan { it.repeatWeek(state.week, count) } }
    }

    fun undoLast() {
        val undo = _undo.value ?: return
        _state.update { it?.copy(book = undo.before, editing = null) }
        _undo.value = null
    }

    fun undoShown(shown: Undo) {
        _undo.compareAndSet(shown, null)
    }

    /** L'exercice tel qu'il est prévu le plus récemment dans le plan, sinon tel qu'il a été fait la dernière fois. */
    fun plannedLike(key: String): PlannedExercise {
        val state = _state.value
        val planned = state?.book?.current?.let { plan -> plan.weeks[state.week].lift(key) ?: plan.liftBefore(state.week, key)?.second }
        if (planned != null) return planned

        val last = _catalog.value?.library?.get(key)?.last

        return PlannedExercise(key).let { if (last == null) it else it.like(last) }
    }

    private fun rememberFor(message: String) {
        _undo.value = _state.value?.let { Undo(message, it.book) }
    }

    private fun changeWeek(change: (UiState, Week) -> Week) =
        _state.update { state -> state?.withWeek { change(state, it) } }

    private fun UiState.withWeek(change: (Week) -> Week): UiState = withPlan { it.updateWeek(week, change) }

    private fun UiState.withPlan(change: (Plan) -> Plan): UiState {
        val plan = book.current ?: return this

        return copy(book = book.copy(plans = book.plans.map { if (it.id == plan.id) change(it) else it }))
    }
}
