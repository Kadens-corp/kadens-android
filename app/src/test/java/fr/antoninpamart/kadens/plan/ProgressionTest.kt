package fr.antoninpamart.kadens.plan

import fr.antoninpamart.kadens.plan.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressionTest {
    private val lift = Session(lineage = "push", blocks = listOf(Block(listOf(Planned("bench", sets = 5, reps = 8, weightKg = 80.0), Planned("pushdown", sets = 3, reps = 12)))))
    private val plan = Plan("Force", List(5) { Week().addSession(0, lift.duplicate()) })
    private val target = plan.targets(LIBRARY).first()

    private fun Plan.bench() = weeks.map { week -> week.sessions.single().exercises.first().let { it.weightKg to it.sets } }

    @Test
    fun `la charge monte, la decharge garde le poids et coupe les series`() {
        val ramp = plan.defaultRamp(target).copy(easy = setOf(3))

        val after = plan.apply(ramp, LIBRARY)

        assertEquals(listOf(80.0 to 5, 82.5 to 5, 85.0 to 5, 85.0 to 3, 87.5 to 5), after.bench())
        // Le reste de la séance ne bouge pas.
        assertTrue(after.weeks.all { it.sessions.single().exercises[1] == lift.exercises[1] })
    }

    @Test
    fun `appliquer deux fois donne le meme plan, et une decharge s'annule`() {
        val eased = plan.apply(plan.defaultRamp(target).copy(easy = setOf(2)), LIBRARY)
        val again = eased.defaultRamp(target)

        assertEquals(setOf(2), again.easy)
        assertEquals(eased, eased.apply(again, LIBRARY))
        assertEquals(List(5) { 80 + it * 2.5 to 5 }, eased.apply(again.copy(easy = emptySet()), LIBRARY).bench())
    }

    @Test
    fun `une seance faite ne bouge pas`() {
        val done = plan.updateWeek(1) { week ->
            week.replaceSession(week.sessions.single().copy(calendar = OnCalendar("2026-12-21", SessionStatus.DONE, listOf(done("bench", 84.0, 8, 8, 8, 8, 8)))))
        }
        val ramp = done.defaultRamp(target)

        assertEquals(RampStatus.DONE, done.preview(ramp, LIBRARY)[1].status)
        assertEquals(84.0, done.preview(ramp, LIBRARY)[1].done)
        assertEquals(listOf(80.0, 80.0, 85.0, 87.5, 90.0), done.apply(ramp, LIBRARY).bench().map { it.first })
    }

    @Test
    fun `une sortie longue s'allonge et se raccourcit en decharge`() {
        val long = run(13_000)
        val trail = Plan("Trail", List(4) { Week().addSession(6, long.duplicate()) })
        val distance = trail.targets(LIBRARY).single()

        val after = trail.apply(trail.defaultRamp(distance).copy(easy = setOf(2)), LIBRARY)

        assertEquals(Growth.METERS, distance.default)
        assertEquals(listOf(13_000, 14_000, 9_000, 15_000), after.sessions.map { it.exercises.single().meters })
    }

    @Test
    fun `un fractionne gagne des tours`() {
        val intervals = Session(blocks = listOf(Block(listOf(Planned("run", EffortType.DISTANCE, meters = 400)), rounds = 6)))
        val vma = Plan("VMA", List(3) { Week().addSession(1, intervals.duplicate()) })

        assertEquals(listOf(6, 7, 8), vma.apply(vma.defaultRamp(vma.targets(LIBRARY).single()), LIBRARY).sessions.map { it.blocks.single().rounds })
    }

    @Test
    fun `un exercice au poids du corps progresse en repetitions`() {
        assertEquals(Growth.REPS, plan.targets(LIBRARY)[1].default)
        assertEquals(Growth.WEIGHT, target.default)
    }

    @Test
    fun `alleger une semaine coupe les series et les distances`() {
        val mixed = Plan("Mixte", listOf(Week().addSession(0, gym("bench" to 5)).addSession(1, run(10_000)), Week()))

        val eased = mixed.easeWeeks(setOf(0), LIBRARY)

        assertEquals(3, gymSets(eased.sessions, LIBRARY))
        assertEquals(6.5, km(eased.sessions, LIBRARY, Activity.RUNNING), 1e-9)
    }
}
