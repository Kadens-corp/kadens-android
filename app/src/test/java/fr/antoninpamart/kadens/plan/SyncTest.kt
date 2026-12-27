package fr.antoninpamart.kadens.plan

import fr.antoninpamart.kadens.plan.data.ApiPlanRef
import fr.antoninpamart.kadens.plan.data.ApiSession
import fr.antoninpamart.kadens.plan.data.Conflict
import fr.antoninpamart.kadens.plan.data.ConflictException
import fr.antoninpamart.kadens.plan.data.ForbiddenException
import fr.antoninpamart.kadens.plan.data.GoneException
import fr.antoninpamart.kadens.plan.data.RefusedException
import fr.antoninpamart.kadens.plan.data.KadensException
import fr.antoninpamart.kadens.plan.data.KadensApi
import fr.antoninpamart.kadens.plan.data.Planning
import fr.antoninpamart.kadens.plan.data.Sync
import fr.antoninpamart.kadens.plan.data.keepBoth
import fr.antoninpamart.kadens.plan.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncTest {
    private val site = FakeSite()
    private var book = PlanBook()
    private val sync = Sync(site, { LIBRARY }, { book }, { book = it(book) })

    private fun plan(name: String) = Plan(name, listOf(Week().addSession(0, gym("bench" to 3))))

    private fun edit(name: String) {
        book = book.copy(plans = book.plans.map { it.copy(name = name, changed = true) })
    }

    @Test
    fun `un plan part une fois, sans double, avec un titre a chaque seance`() {
        book = PlanBook(listOf(plan("Force")))

        repeat(2) { assertEquals(emptyList<Conflict>(), sync.all {}) }

        assertEquals("Pectoraux", site.plans.values.single().sessions.single().title)
        assertEquals("", book.current!!.sessions.single().title)
        assertFalse(book.current!!.changed)
    }

    @Test
    fun `un plan du site arrive, suit ses changements, puis disparait avec lui`() {
        val plan = plan("Trail")
        site.edit(plan)
        sync.all {}
        assertEquals(listOf("Trail"), book.plans.map { it.name })

        site.edit(plan.copy(name = "Trail 2"))
        sync.all {}
        assertEquals(listOf("Trail 2"), book.plans.map { it.name })

        // Donné à un athlète : le contenu n'a pas bougé, le propriétaire si.
        site.plans.replaceAll { _, given -> given.copy(athlete = 7) }
        sync.all {}
        assertEquals(listOf<Int?>(7), book.plans.map { it.athlete })

        site.plans.clear()
        sync.all {}
        assertTrue(book.plans.isEmpty())
    }

    @Test
    fun `change des deux cotes, rien n'est ecrase sans choix`() {
        book = PlanBook(listOf(plan("Force")))
        sync.all {}
        site.edit(site.plans.values.single().copy(name = "Site"))
        edit("Téléphone")

        val conflict = sync.all {}.single()
        assertEquals("Site", site.plans.values.single().name)
        assertEquals("Téléphone", book.current!!.name)

        val before = book
        sync.keepMine(conflict)
        assertEquals("Téléphone", site.plans.values.single().name)

        assertEquals(listOf("Site", "Téléphone (téléphone)"), before.keepBoth(conflict).plans.map { it.name })
    }

    @Test
    fun `une seance encore vide attend avant de partir`() {
        val draft = Session()
        book = PlanBook(sessions = listOf(SavedSession(draft)))
        sync.push()
        assertTrue(site.sessions.isEmpty())

        book = PlanBook(sessions = listOf(SavedSession(draft.copy(title = "Push"))))
        sync.push()
        assertEquals(1, site.sessions.size)
        assertEquals(listOf(draft.id), book.withoutSession(draft.id).deletedSessions.toList())
    }

    @Test
    fun `un plan refuse ne retient pas les autres`() {
        book = PlanBook(listOf(plan("Bancal"), plan("Force")))
        site.refuses = mapOf("Bancal" to RefusedException("exercice inconnu."))

        sync.all {}

        assertEquals(listOf("Force"), site.plans.values.map { it.name })
        assertEquals(listOf(true, false), book.plans.map { it.changed })
        assertTrue(sync.refused.single().startsWith("« Bancal »"))
    }

    @Test
    fun `le plan d'un athlete qu'on ne suit plus quitte le telephone`() {
        book = PlanBook(listOf(plan("Perdu"), plan("Force")))
        site.refuses = mapOf("Perdu" to ForbiddenException())

        sync.all {}

        assertEquals(listOf("Force"), book.plans.map { it.name })
        assertTrue(sync.refused.single().startsWith("« Perdu »"))
    }

    @Test
    fun `supprime sur le site mais modifie ici, le plan est renvoye`() {
        book = PlanBook(listOf(plan("Force")))
        sync.all {}
        site.plans.clear()
        edit("Force 2")

        sync.all {}

        assertEquals("Force 2", site.plans.values.single().name)
        assertEquals("Force 2", book.current!!.name)
    }

    @Test
    fun `modifie pendant l'envoi, le plan reste a envoyer`() {
        book = PlanBook(listOf(plan("Force")))
        site.whilePutting = { edit("Force +") }

        sync.push()
        assertTrue(book.current!!.changed)

        site.whilePutting = {}
        assertEquals(emptyList<Conflict>(), sync.push())
        assertEquals("Force +", site.plans.values.single().name)
    }

    @Test
    fun `supprimer un plan ici le supprime la-bas, sans qu'il revienne`() {
        book = PlanBook(listOf(plan("Force")))
        sync.all {}
        book = PlanBook(deletedPlans = book.plans.map { it.id })

        sync.all {}

        assertTrue(site.plans.isEmpty())
        assertEquals(PlanBook(), book)
    }

    @Test
    fun `une seance changee des deux cotes laisse les deux versions`() {
        book = PlanBook(sessions = listOf(SavedSession(gym("bench" to 3).copy(title = "Push"))))
        sync.all {}
        val id = book.sessions.single().id
        site.sessions[id] = site.sessions.getValue(id).let { it.copy(session = it.session.copy(description = "site"), revision = "autre") }
        book = book.copy(sessions = book.sessions.map { it.copy(session = it.session.copy(title = "Push lourd"), changed = true) })

        sync.all {}
        sync.all {}

        assertEquals(setOf("Push lourd", "Push (site)"), site.sessions.values.map { it.session.title }.toSet())
        assertEquals(site.sessions.keys, book.sessions.map { it.id }.toSet())
    }
}

/** Le contrat du serveur : un identifiant, une révision, un refus si elle a bougé. */
private class FakeSite : KadensApi {
    val plans = linkedMapOf<String, Plan>()
    val sessions = linkedMapOf<String, SavedSession>()
    var whilePutting: () -> Unit = {}
    var refuses: Map<String, KadensException> = emptyMap()
    private var clock = 0

    fun edit(plan: Plan): Plan = plan.copy(server = OnServer("r${++clock}"), changed = false).also { plans[plan.id] = it }

    override fun planning(athlete: Int?) = Planning(
        plans = plans.values.map { ApiPlanRef(it.id, it.name, it.server!!.revision, athlete = it.athlete) },
        sessions = sessions.values.map { ApiSession(it.session, revision = it.revision) },
    )

    override fun plan(id: String) = plans[id] ?: throw GoneException()

    override fun putPlan(plan: Plan): Plan {
        whilePutting()
        refuses[plan.name]?.let { throw it }
        val known = plans[plan.id]
        if (known == null && plan.server != null) throw GoneException()
        if (known != null && known.server!!.revision != plan.server?.revision) throw ConflictException()

        return edit(plan)
    }

    override fun deletePlan(id: String) { plans.remove(id) }

    override fun session(id: String) = sessions[id] ?: throw GoneException()

    override fun putSession(saved: SavedSession): SavedSession {
        if ((sessions[saved.id]?.revision ?: "") != saved.revision) throw ConflictException()

        return saved.copy(revision = "r${++clock}", changed = false).also { sessions[saved.id] = it }
    }

    override fun deleteSession(id: String) { sessions.remove(id) }

    override fun schedulePlan(id: String, startsOn: String) = plan(id)
    override fun clearPlan(id: String) = plan(id)
    override fun sharePlan(id: String, open: Boolean) = plan(id)
    override fun givePlan(id: String, athlete: Int, keep: Boolean) = Unit
    override fun scheduleSession(id: String, date: String, done: Boolean) = Unit
    override fun shareSession(id: String, open: Boolean) = session(id)
    override fun giveSession(id: String, athlete: Int) = Unit
    override fun putExercise(exercise: Exercise) = Unit
    override fun putExerciseImage(key: String, jpeg: ByteArray) = Unit
    override fun renewFeed() = ""
    override fun exportPlan(id: String) = ByteArray(0)
    override fun exportSession(id: String) = ByteArray(0)
}
