package fr.antoninpamart.kadens.plan

import fr.antoninpamart.kadens.plan.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le réalisé sert de référence, et le plan reste le plan. */
class DoneTest {
    private val push = Session(lineage = "push", blocks = listOf(Block(listOf(Planned("bench", sets = 4, reps = 8, weightKg = 80.0), Planned("pushdown", sets = 3, reps = 12, weightKg = 20.0)))))

    private fun plan(vararg sessions: Session) = Plan("Force", sessions.map { Week().addSession(0, it.copy(id = newId())) })

    private fun at(kg: Double) = push.updateExercise(push.exercises[0].id) { it.with(Field.WEIGHT, kg) }

    private fun Plan.bench(week: Int) = weeks[week].sessions.single().let { it to it.exercises.first() }

    private fun Plan.reference(week: Int) = bench(week).let { (session, planned) -> reference(week, session, planned, LIBRARY) }

    @Test
    fun `la semaine suivante se compare a ce qui a ete fait`() {
        val plan = plan(push.doneWith(done("bench", 77.5, 8, 8, 6, 5), done("pushdown", 20.0, 12, 12, 12)), at(80.0))

        val before = plan.reference(1)!!

        assertEquals("8, 8, 6, 5 à 77,5 kg", describeDone(before.done!!, Activity.GYM))
        assertEquals("4 × 8 à 80 kg", describe(before.planned))
        assertFalse(before.held)
        assertEquals("+2,5 kg", changeAround(before.value, plan.bench(1).second))
        // Le plan, lui, n'a pas bougé.
        assertEquals(80.0, plan.bench(0).second.weightKg)
    }

    @Test
    fun `des repetitions manquees se voient a charge egale`() {
        val plan = plan(push.doneWith(done("bench", 80.0, 8, 8, 6, 5)), push)

        assertEquals("+5 rep. au total", changeAround(plan.reference(1)!!.value, plan.bench(1).second))
        assertTrue(plan.weeks[0].sessions.single().isLighter(LIBRARY))
    }

    @Test
    fun `une seance ratee fait remonter a la fois d'avant`() {
        val plan = plan(push.doneWith(done("bench", 80.0, 8, 8, 8, 8)), at(82.5).missed(), at(85.0))

        val before = plan.reference(2)!!

        assertEquals(0, before.week)
        assertEquals(1, before.skipped)
        assertTrue(before.held)
        // Jamais faite : le prévu, faute de mieux.
        assertEquals(80.0, plan(push.missed(), push).reference(1)!!.value.weightKg)
    }

    @Test
    fun `sans detail, le prevu reste la reference`() {
        val plan = plan(push.doneWith(), push)

        assertNull(plan.reference(1)!!.done)
        assertNull(plan.reference(1)!!.skipped)
        assertFalse(plan.weeks[0].sessions.single().isLighter(LIBRARY))
    }

    @Test
    fun `le meme exercice deux fois se retrouve a son rang`() {
        val twice = Session(lineage = "push", blocks = listOf(Block(listOf(Planned("bench", sets = 1, reps = 3, weightKg = 90.0), Planned("bench", sets = 2, reps = 8, weightKg = 70.0)))))
        val plan = plan(twice.doneWith(done("bench", 72.5, 8, 8, rank = 1)), twice)
        val now = plan.weeks[1].sessions.single()

        val (first, second) = now.exercises.map { plan.reference(1, now, it, LIBRARY)!! }

        assertNull(first.done)
        assertEquals(0, first.skipped)
        assertEquals(72.5, second.done!!.weightKg)
    }

    @Test
    fun `une charge laissee libre ne fait pas un ecart`() {
        val free = push.updateExercise(push.exercises[0].id) { it.with(Field.WEIGHT, null) }
        val plan = plan(free.doneWith(done("bench", 60.0, 8, 8, 8, 8)), free)

        assertTrue(plan.reference(1)!!.held)
        assertNull(changeAround(plan.reference(1)!!.value, plan.bench(1).second))
    }

    @Test
    fun `reprendre le realise garde le repos et la consigne`() {
        val planned = Planned("bench", sets = 4, reps = 8, weightKg = 82.5, restSeconds = 180, notes = "Lent")
        val plan = plan(push.doneWith(done("bench", 77.5, 8, 8, 8, 8), done("pushdown", 22.5, 12, 12, 10)), push.copy(blocks = listOf(Block(listOf(planned, push.exercises[1])))))
        val now = plan.weeks[1].sessions.single()

        val after = plan.adoptDone(1, now, LIBRARY)

        assertEquals(planned.copy(weightKg = 77.5), after.exercises[0])
        // Dix au lieu de douze : on vise encore douze, à la charge faite.
        assertEquals(push.exercises[1].copy(weightKg = 22.5), after.exercises[1])
    }

    @Test
    fun `les totaux comptent le fait, exercices en plus compris`() {
        val plan = plan(push.doneWith(done("bench", 80.0, 8, 8, 8), done("deadlift", 100.0, 5, 5, rank = null)), push, push.missed())

        val sets = plan.volumeTrends(LIBRARY).first { it.label == "Séries" }.cells

        assertEquals(listOf("5", "7", "0"), sets.map { it?.value })
        assertEquals(listOf("7", null, "7"), sets.map { it?.planned })
        // En plus ne compense pas ce qui manque.
        assertEquals("3/7 sér.", plan.weeks[0].sessions.single().shortfall(LIBRARY))
        val bench = plan.exerciseTrends(LIBRARY).first { it.label == BENCH.name }.cells
        assertEquals(listOf("80 kg", "80 kg", "–"), bench.map { it?.value })
        assertEquals(listOf(null, "+1 sér.", null), bench.map { it?.change })
    }

    @Test
    fun `des tours se comptent une serie par tour`() {
        val circuit = Session(lineage = "c", blocks = listOf(Block(listOf(Planned("pushdown", sets = 1, reps = 12, weightKg = 20.0)), rounds = 3)))
        val plan = plan(circuit.doneWith(done("pushdown", 22.5, 12, 12, 12)), circuit)

        val before = plan.reference(1, plan.weeks[1].sessions.single(), plan.weeks[1].sessions.single().exercises.single(), LIBRARY)!!

        assertTrue(before.held)
        assertEquals("1 × 12 à 22,5 kg", describeDone(before.done!!, Activity.GYM))
        assertEquals(3, gymSets(plan.actual(LIBRARY).weeks[0].sessions, LIBRARY))
    }

    @Test
    fun `une sortie importee compte en kilometres`() {
        val out = run(10_000).copy(lineage = "run")
        val plan = plan(out.copy(calendar = OnCalendar("2026-12-21", SessionStatus.DONE, listOf(DoneExercise("run", 1, seconds = 2640, meters = 8043, rank = 0)))), run(12_000).copy(lineage = "run"))
        val now = plan.weeks[1].sessions.single()

        val before = plan.reference(1, now, now.exercises.single(), LIBRARY)!!

        assertEquals("8 km à 5:28 /km", describeDone(before.done!!, Activity.RUNNING))
        assertEquals("+4 km", changeAround(before.value, now.exercises.single(), Activity.RUNNING))
        assertEquals("8/10 km", plan.weeks[0].sessions.single().shortfall(LIBRARY))
    }

    @Test
    fun `un fractionne importe ne se repartit pas entre ses etapes`() {
        val intervals = Session(lineage = "vma", blocks = listOf(Block(listOf(Planned("run", EffortType.DISTANCE, meters = 400), Planned("run", EffortType.DISTANCE, meters = 200)), rounds = 10)))
        val plan = plan(intervals.copy(calendar = OnCalendar("2026-12-21", SessionStatus.DONE, listOf(DoneExercise("run", 1, seconds = 2400, meters = 7000, rank = 0)))), intervals)
        val now = plan.weeks[1].sessions.single()

        assertNull(plan.reference(1, now, now.exercises.first(), LIBRARY)!!.done)
        assertEquals(7.0, km(plan.actual(LIBRARY).weeks[0].sessions, LIBRARY, Activity.RUNNING), 1e-9)
    }

    private fun Plan.restart() = targets(LIBRARY).first().let { restart(it, Growth.WEIGHT, 2.5, LIBRARY) }

    @Test
    fun `la progression propose de repartir du realise`() {
        // Tout est passé : rien à proposer.
        assertNull(plan(push.doneWith(done("bench", 80.0, 8, 8, 8, 8)), at(82.5), at(85.0)).restart())

        // Des répétitions ont manqué : on refait la même charge.
        val short = plan(push.doneWith(done("bench", 80.0, 8, 8, 6, 5)), at(82.5), at(85.0))
        val again = short.restart()!!
        assertEquals(80.0, again.ramp.start, 0.0)
        assertEquals(1, again.ramp.from)
        assertEquals(listOf(80.0, 80.0, 82.5), short.apply(again.ramp, LIBRARY).weeks.indices.map { short.apply(again.ramp, LIBRARY).bench(it).second.weightKg })

        // Plus lourd que prévu : un cran au-dessus du fait.
        assertEquals(87.5, plan(push.doneWith(done("bench", 85.0, 8, 8, 8, 8)), at(82.5)).restart()!!.ramp.start, 0.0)
        // Une semaine ratée : la montée reprend où elle s'était arrêtée.
        assertEquals(82.5, plan(push.doneWith(done("bench", 80.0, 8, 8, 8, 8)), at(82.5).missed(), at(85.0)).restart()!!.ramp.start, 0.0)
    }

    @Test
    fun `une decharge faite ne fait pas redescendre la suite`() {
        val easy = at(85.0).let { it.updateExercise(it.exercises[0].id) { line -> line.with(Field.SETS, 2.0) } }
        val plan = plan(push.doneWith(done("bench", 80.0, 8, 8, 8, 8)), easy.doneWith(done("bench", 60.0, 8, 8)), at(82.5))

        assertNull(plan.restart())
    }

    @Test
    fun `le suivi dit chaque exercice, fait, pas fait ou en plus`() {
        val facts = push.doneWith(done("bench", 80.0, 8, 8, 6, 5), done("deadlift", 100.0, 5, 5, rank = null)).facts(LIBRARY)

        assertEquals(
            listOf(
                Fact("bench", FactKind.DIFFERENT, "4 × 8 à 80 kg", "8, 8, 6, 5 à 80 kg"),
                Fact("pushdown", FactKind.SKIPPED, "3 × 12 à 20 kg"),
                Fact("deadlift", FactKind.EXTRA, done = "2 × 5 à 100 kg"),
            ),
            facts,
        )
        assertEquals(FactKind.AS_PLANNED, push.doneWith(done("bench", 80.0, 8, 8, 8, 8)).facts(LIBRARY).first().kind)
        // Plus lourd que prévu : tout est passé, mais ce n'est pas « comme prévu ».
        assertEquals(FactKind.DIFFERENT, push.doneWith(done("bench", 85.0, 8, 8, 8, 8)).facts(LIBRARY).first().kind)
    }

    @Test
    fun `sans detail, le suivi ne pretend rien`() {
        for (session in listOf(push, push.doneWith(), push.missed())) {
            assertEquals(listOf(FactKind.UNTOLD, FactKind.UNTOLD), session.facts(LIBRARY).map { it.kind })
            assertTrue(session.facts(LIBRARY).all { it.done == null })
        }
    }

    @Test
    fun `le suivi montre les tours, le max de repetitions et les series sans valeur`() {
        val circuit = Session(blocks = listOf(Block(listOf(Planned("pushdown", sets = 1, reps = 12, weightKg = 20.0)), rounds = 3), Block(listOf(Planned("bench", EffortType.AMRAP, seconds = 600)))))
        val facts = circuit.doneWith(done("pushdown", 20.0, 12, 12, 12), done("bench", null, 20, 15)).facts(LIBRARY)

        assertEquals(Fact("pushdown", FactKind.AS_PLANNED, "3 tours de 1 × 12 à 20 kg", "3 × 12 à 20 kg"), facts[0])
        assertEquals("20, 15", facts[1].done)
        val ticked = DoneExercise("bench", 3, rank = 0, lines = List(3) { SetLine() })
        assertEquals("3 séries", push.doneWith(ticked).facts(LIBRARY).first().done)
    }

    @Test
    fun `une sortie va a son etape, un fractionne garde son total`() {
        val total = DoneExercise("run", 1, seconds = 2400, meters = 7000, rank = 0)
        val single = run(8000).doneWith(total)
        val steps = Session(blocks = listOf(Block(listOf(Planned("run", EffortType.DISTANCE, meters = 400), Planned("run", EffortType.DISTANCE, meters = 200)), rounds = 10))).doneWith(total)

        assertEquals(Fact("run", FactKind.DIFFERENT, "8 km", "7 km à 5:43 /km"), single.facts(LIBRARY).single())
        assertEquals(emptyList<String>(), single.totals(LIBRARY))
        assertEquals(listOf("7 km à 5:43 /km"), steps.totals(LIBRARY))
        assertEquals(listOf(FactKind.UNTOLD, FactKind.UNTOLD), steps.facts(LIBRARY).map { it.kind })
    }
}
