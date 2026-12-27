package fr.antoninpamart.kadens.plan

import fr.antoninpamart.kadens.plan.data.PlanStore
import fr.antoninpamart.kadens.plan.data.library
import fr.antoninpamart.kadens.plan.data.parsePlanning
import fr.antoninpamart.kadens.plan.data.withStableKeys
import fr.antoninpamart.kadens.plan.model.*
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlanTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val library = LIBRARY

    @Test
    fun `une serie vaut 1 pour chaque principal et un demi pour un secondaire`() {
        assertEquals(
            mapOf(
                TargetArea.CHEST to 3.0, TargetArea.TRICEPS to 1.5,
                TargetArea.GLUTES to 4.0, TargetArea.HAMSTRINGS to 4.0, TargetArea.BACK to 2.0,
            ),
            muscleSets(listOf(gym("bench" to 3, "deadlift" to 4)), library),
        )
    }

    @Test
    fun `les tours multiplient les series, l'echauffement n'en est pas une, courir non plus`() {
        val session = Session(blocks = listOf(
            Block(listOf(Planned("bench").withLines(listOf(SetLine(SetType.WARMUP, 10, 40.0), SetLine(reps = 8, weightKg = 80.0), SetLine(SetType.DROP_SET, 8, 60.0)))), rounds = 2),
            Block(listOf(Planned("run", EffortType.DISTANCE, meters = 8000))),
        ))

        assertEquals(mapOf(TargetArea.CHEST to 4.0, TargetArea.TRICEPS to 2.0), muscleSets(listOf(session), library))
        assertEquals(4, gymSets(listOf(session), library))
        assertEquals(2 * (8 * 80.0 + 8 * 60.0), tonnage(listOf(session), library), 1e-9)
        assertEquals(8.0, km(listOf(session), library, Activity.RUNNING), 1e-9)
    }

    @Test
    fun `une course sans distance donne sa duree, et rien si elle n'est pas chiffree`() {
        fun volume(planned: Planned) = volume(listOf(Session(blocks = listOf(Block(listOf(planned))))), library, Activity.RUNNING)

        assertEquals("5 min", volume(Planned("run", EffortType.SETS_TIME, sets = 10, seconds = 30)))
        assertEquals("", volume(Planned("run", EffortType.DISTANCE)))
    }

    @Test
    fun `la duree suit le calcul du site`() {
        val lifts = Block(listOf(
            Planned("bench", sets = 4, reps = 10, restSeconds = 90),
            Planned("pushdown", sets = 3, reps = 10),
        ))
        assertEquals(4 * (60 + 90) + 3 * (60 + 180), Session(blocks = listOf(lifts)).estimatedSeconds())

        // Enchaînés : le premier ne repose plus.
        val superset = lifts.copy(exercises = lifts.exercises.mapIndexed { i, it -> it.copy(linked = i == 1) }, rounds = 2)
        assertEquals(2 * (4 * 60 + 3 * (60 + 180)), Session(blocks = listOf(superset)).estimatedSeconds())

        val run = Session(blocks = listOf(Block(listOf(Planned("run", EffortType.DISTANCE, meters = 10_000, pace = 330)))))
        assertEquals(55, run.estimatedMinutes())
    }

    @Test
    fun `corriger une semaine recopiee ne touche pas les autres`() {
        val session = run(10_000)
        val plan = Plan("Test", List(4) { Week() })
            .updateWeek(0) { it.addSession(2, session) }
            .copyWeek(from = 0, to = listOf(1, 3))

        val copy = plan.weeks[1].days[2].single()
        assertNotEquals(session.id, copy.id)
        assertEquals(session.lineage, copy.lineage)
        assertTrue(plan.weeks[2].isEmpty)
        assertEquals(0, plan.sameAs(1))

        val edited = plan.updateWeek(1) { it.replaceSession(run(14_000).copy(id = copy.id)) }
        assertEquals(listOf(10.0, 14.0, 0.0, 10.0), edited.weeks.map { km(it.sessions, library, Activity.RUNNING) })
        assertNull(edited.sameAs(1))
    }

    @Test
    fun `recopier une semaine garde les seances deja faites`() {
        val done = gym("bench" to 3).copy(calendar = OnCalendar("2026-12-21", SessionStatus.DONE))
        val plan = Plan("Test", listOf(Week().addSession(0, gym("deadlift" to 4)), Week().addSession(0, done).addSession(1, run())))

        val after = plan.copyWeek(0, listOf(1)).weeks[1]

        assertEquals(done, after.days[0].first())
        assertEquals(listOf(2, 0), after.days.take(2).map { it.size })
        assertNull(after.days[0].last().calendar)
    }

    @Test
    fun `deplacer une seance la garde entiere, d'une semaine a l'autre aussi`() {
        val first = run()
        val second = run()
        val plan = Plan("Test", listOf(Week().addSession(0, first).addSession(0, second), Week()))

        assertEquals(plan, plan.moveSession(first.id, 0, 0))
        val moved = plan.moveSession(first.id, 1, 5)
        assertEquals(listOf(second), moved.weeks[0].days[0])
        assertEquals(listOf(first), moved.weeks[1].days[5])
    }

    @Test
    fun `refaire une seance d'autres jours donne des copies independantes`() {
        val session = gym("bench" to 4)
        val plan = Plan("Test", listOf(Week().addSession(0, session), Week())).copySession(session.id, listOf(0, 1), listOf(2, 4))

        assertEquals(listOf(listOf(1, 0, 1, 0, 1, 0, 0), listOf(0, 0, 1, 0, 1, 0, 0)), plan.weeks.map { week -> week.days.map { it.size } })
        assertEquals(5, plan.sessions.map { it.id }.toSet().size)
    }

    @Test
    fun `un superset se fait, se defait et ne garde jamais de trou`() {
        val session = gym("bench" to 3, "deadlift" to 3, "pushdown" to 3)
        val (a, b, c) = session.exercises.map { it.id }
        fun Session.links() = exercises.map { it.linked }

        val all = session.toggleLinkAfter(a).toggleLinkAfter(b)
        assertEquals(listOf(false, true, true), all.links())
        assertTrue(all.isLinkedToNext(b))
        assertFalse(all.isLinkedToNext(c))
        // Le premier retiré, les deux autres restent ensemble.
        assertEquals(listOf(false, true), all.removeExercise(a).links())
        // Posé entre deux exercices enchaînés, un exercice les rejoint ; posé après, il en sort.
        val pair = session.toggleLinkAfter(a)
        val block = session.blocks.single().id
        assertEquals(listOf(a, c, b), pair.moveExercise(c, block, 1).exercises.map { it.id })
        assertEquals(listOf(false, true, true), pair.moveExercise(c, block, 1).links())
        assertEquals(listOf(false, false, false), all.moveExercise(b, block, 2).toggleLinkAfter(a).links())
    }

    @Test
    fun `regler une charge decale toutes les series de travail`() {
        val pyramid = Planned("bench").withLines(listOf(
            SetLine(SetType.WARMUP, 10, 40.0), SetLine(reps = 8, weightKg = 60.0), SetLine(reps = 6, weightKg = 70.0), SetLine(reps = 4, weightKg = 80.0),
        ))

        assertEquals(80.0, pyramid[Field.WEIGHT])
        assertEquals(listOf(40.0, 62.5, 72.5, 82.5), pyramid.with(Field.WEIGHT, 82.5).detailed.map { it.weightKg })
        assertEquals(listOf(SetType.WARMUP, SetType.NORMAL, SetType.NORMAL), pyramid.with(Field.SETS, 2.0).detailed.map { it.type })
        assertEquals(4, pyramid.with(Field.SETS, 4.0).workingSets)
        assertEquals(Triple(3, 8, 80.0), pyramid.withoutDetailedSets().let { Triple(it.sets, it.reps, it.weightKg) })
    }

    @Test
    fun `ce qu'on ecrit au clavier est lu dans l'unite du sport`() {
        fun read(field: Field, text: String, activity: Activity = Activity.RUNNING, type: EffortType = EffortType.DISTANCE) =
            parseField(field, text, activity, type).getOrThrow()

        assertEquals(12_500.0, read(Field.METERS, "12,5"))
        assertEquals(400.0, read(Field.METERS, "400 m"))
        assertEquals(400.0, read(Field.METERS, "400", Activity.SWIMMING))
        for (text in listOf("5:30", "5,30", "530", "5,5")) assertEquals(330.0, read(Field.PACE, text))
        assertEquals(300.0, read(Field.PACE, "5"))
        assertEquals(120.0, read(Field.PACE, "30", Activity.CYCLING))
        assertEquals(1050.0, read(Field.PACE, "1:45", Activity.SWIMMING))
        assertEquals(45.0, read(Field.SECONDS, "45", Activity.GYM, EffortType.SETS_TIME))
        assertEquals(2700.0, read(Field.SECONDS, "45", type = EffortType.DURATION))
        assertEquals(3900.0, read(Field.SECONDS, "1:05:00", type = EffortType.DURATION))
        assertNull(read(Field.WEIGHT, " "))
        assertTrue(parseField(Field.PACE, "vite", Activity.RUNNING, EffortType.DISTANCE).isFailure)
        assertEquals("30", PaceUnit.KMH.format(120))
        assertEquals("30,5", PaceUnit.KMH.format(PaceUnit.KMH.step(120, up = true)))
    }

    @Test
    fun `reecrire une valeur sans la toucher ne la change pas`() {
        val cases = listOf(
            Triple(Field.METERS, 21_097.0, Activity.RUNNING), Triple(Field.METERS, 400.0, Activity.RUNNING), Triple(Field.METERS, 1500.0, Activity.SWIMMING),
            Triple(Field.SECONDS, 90.0, Activity.RUNNING), Triple(Field.SECONDS, 5400.0, Activity.RUNNING), Triple(Field.PACE, 330.0, Activity.RUNNING),
            Triple(Field.PACE, 1050.0, Activity.SWIMMING), Triple(Field.WEIGHT, 41.25, Activity.GYM), Triple(Field.CAP, 750.0, Activity.GYM), Triple(Field.REST, 45.0, Activity.GYM),
        )
        for ((field, value, activity) in cases) {
            assertEquals(value, parseField(field, typedValue(field, value, activity, EffortType.DURATION), activity, EffortType.DURATION).getOrThrow())
        }
        assertEquals(90.0, parseField(Field.SECONDS, typedValue(Field.SECONDS, 90.0, Activity.GYM, EffortType.SETS_TIME), Activity.GYM, EffortType.SETS_TIME).getOrThrow())
    }

    @Test
    fun `une distance invraisemblable se signale`() {
        assertTrue(Planned("run", EffortType.DISTANCE, meters = 400_000).suspiciousDistance(Activity.RUNNING))
        assertFalse(Planned("run", EffortType.DISTANCE, meters = 42_195).suspiciousDistance(Activity.RUNNING))
        assertFalse(Planned("bike", EffortType.DISTANCE, meters = 200_000).suspiciousDistance(Activity.CYCLING))
    }

    @Test
    fun `le titre suit les muscles principaux`() {
        // Les triceps ne sont que secondaires au développé couché.
        assertEquals("Pectoraux", sessionTitle(gym("bench" to 4), library))
        assertEquals("Triceps, pectoraux", sessionTitle(gym("bench" to 4, "pushdown" to 3), library))
        assertEquals("Push", sessionTitle(gym("bench" to 4).copy(title = " Push "), library))
        assertEquals("Course", sessionTitle(run(), library))
    }

    @Test
    fun `la recherche ignore accents et ordre et met les principaux devant`() {
        val gym = library.values.filter { it.activity == Activity.GYM }

        assertEquals(listOf("bench"), searchExercises(gym, "couche developpe").map { it.key })
        assertEquals(listOf("bench"), searchExercises(gym, "bench").map { it.key })
        assertEquals(listOf("pushdown", "bench"), searchExercises(gym, "", TargetArea.TRICEPS).map { it.key })
        assertEquals(listOf("run"), searchExercises(library.values, "", activity = Activity.RUNNING).map { it.key })
    }

    @Test
    fun `les plus souvent faits passent devant`() {
        val habits = listOf(BENCH.copy(timesDone = 3), DEADLIFT.copy(timesDone = 40), PUSHDOWN.copy(timesDone = 12))

        assertEquals(listOf("deadlift", "pushdown", "bench"), searchExercises(habits, "").map { it.key })
        // Un muscle choisi : le principal d'abord, l'habitude ensuite.
        assertEquals(listOf("pushdown", "bench"), searchExercises(habits, "", TargetArea.TRICEPS).map { it.key })
    }

    @Test
    fun `l'ecart se lit contre la meme seance, au meme rang`() {
        fun intervals(fast: Int, slow: Int) = Session(lineage = "vma", blocks = listOf(Block(listOf(
            Planned("run", EffortType.DISTANCE, meters = fast), Planned("run", EffortType.DISTANCE, meters = slow),
        ))))
        val now = intervals(500, 200)
        val plan = Plan("Test", listOf(Week().addSession(0, intervals(400, 200)).addSession(1, run(20_000)), Week().addSession(0, now)))

        val gaps = now.exercises.map { planned -> plan.before(1, now, planned)?.let { (week, before) -> week to change(before, planned) } }

        assertEquals(listOf(0 to "+100 m", 0 to null), gaps)
    }

    @Test
    fun `l'evolution compare a la derniere fois, meme avec une semaine sautee`() {
        fun week(sets: Int, reps: Int, kg: Double) = Week().addSession(0, Session(blocks = listOf(Block(listOf(Planned("bench", sets = sets, reps = reps, weightKg = kg))))))
        val plan = Plan("Force", listOf(week(4, 8, 80.0), Week(), week(4, 8, 82.5), week(4, 6, 82.5), week(4, 6, 82.5)))

        val trend = plan.exerciseTrends(library).single()

        assertEquals(listOf("80 kg", null, "82,5 kg", "82,5 kg", "82,5 kg"), trend.cells.map { it?.value })
        assertEquals(listOf(null, null, "+2,5 kg", "−2 rep.", null), trend.cells.map { it?.change })
    }

    @Test
    fun `les anciens plans gardent leurs seances`() {
        val file = File(folder.root, "plans.json").apply {
            writeText(
                """
                {"plans":[{"id":"p","name":"Trail","weeks":[
                  {"days":[
                    [{"kind":"run","id":"a"}],
                    [{"kind":"run","id":"b","type":"long","km":17.5}],
                    [{"kind":"gym","id":"c","title":"Haut","exercises":[{"exerciseKey":"bench","weightKg":80.0},{"exerciseKey":"plank","sets":2,"seconds":45}]}],
                    [{"kind":"run","id":"d","title":"VMA","blocks":[{"rounds":6,"steps":[{"meters":400,"pace":240},{"seconds":60,"zone":1}]},{"role":"cooldown","steps":[{"seconds":600}]}]}],
                    [],[],[]]},
                  {"days":[[],[],[{"kind":"gym","id":"e","title":"Haut","exercises":[{"exerciseKey":"bench"}]}],[],[],[],[]]}
                ]}],"currentId":"p"}
                """,
            )
        }

        val plan = PlanStore(file).load().current!!
        val (easy, long, upper, intervals) = plan.weeks[0].sessions

        assertEquals(listOf("Footing", "Sortie longue", "Haut", "VMA"), plan.weeks[0].sessions.map { it.title })
        assertEquals(listOf(8000, 17_500), listOf(easy, long).map { it.exercises.single().meters })
        assertEquals(listOf("3 × 10 à 80 kg", "2 × 45 s"), upper.exercises.map { describe(it) })
        assertEquals(listOf(6, 1), intervals.blocks.map { it.rounds })
        assertEquals(BlockRole.COOLDOWN, intervals.blocks[1].role)
        assertEquals(listOf("400 m à 4:00 /km", "1 min Z1", "10 min"), intervals.exercises.map { describe(it, Activity.RUNNING) })
        // Les deux « Haut » sont la même séance, d'une semaine à l'autre.
        assertEquals(upper.lineage, plan.weeks[1].sessions.single().lineage)
        assertEquals(4, plan.sessions.map { it.lineage }.toSet().size)
    }

    @Test
    fun `le compte Kadens donne la langue, les habitudes et les cles`() {
        val planning = parsePlanning(
            """
            {"exerciseLanguage":"en","bodySilhouette":"male","exercises":[
              {"id":1,"key":"squat","name":"Squat à la barre","nameEn":"Barbell squat","activity":"gym","targetAreas":["quadriceps","glutes"],"primaryAreas":["quadriceps"],"timesDone":77,
               "best":{"date":"2026-11-02","reps":2,"weightKg":130},
               "last":{"date":"2026-12-21","workingSets":4,"tonnageKg":2370,"sets":[{"type":"normal","count":1,"reps":2,"weightKg":130},{"type":"normal","count":3,"reps":6,"weightKg":115}]}},
              {"id":2,"key":"0197","name":"Planche perso","nameEn":null,"activity":"mobility","mine":true}]}
            """,
        )

        val shelf = planning.library()
        assertEquals("Barbell squat", shelf.getValue("squat").name)
        // Les séries habituelles, pas l'essai lourd.
        assertEquals(LastTime("2026-12-21", 4, 6, 115.0, null), shelf.getValue("squat").last)
        assertEquals("2 × 130 kg", describe(shelf.getValue("squat").best!!))
        assertEquals(1, searchExercises(shelf.values, "squat a la barre").size)

        val book = PlanBook(listOf(Plan("P", listOf(Week().addSession(0, gym("id:2" to 3, "squat" to 2))))))
        assertEquals(listOf("0197", "squat"), book.withStableKeys(planning).current!!.sessions.single().exercises.map { it.exerciseKey })
    }

    @Test
    fun `reprendre une seance avec les charges de la derniere fois`() {
        val shelf = library + ("bench" to BENCH.copy(last = LastTime("2026-12-20", 4, 6, 90.0, null)))
        val session = Session(blocks = listOf(Block(listOf(Planned("bench", sets = 3, reps = 8, weightKg = 80.0), Planned("run", EffortType.DISTANCE, meters = 2000)))))

        assertEquals(listOf("3 × 6 à 90 kg", "2 km"), session.fromLastTime(shelf).exercises.map { describe(it) })
    }

    @Test
    fun `les plans survivent a l'enregistrement`() {
        val plan = Plan("Trail", listOf(Week().addSession(1, gym("bench" to 5)).addSession(6, run(18_000).copy(title = "Sortie longue"))))
        val book = PlanBook(listOf(plan), plan.id, sessions = listOf(SavedSession(gym("deadlift" to 3))))
        val store = PlanStore(File(folder.root, "plans.json"))

        store.save(book)

        assertEquals(book, store.load())
    }

    @Test
    fun `un fichier illisible est garde de cote`() {
        val file = File(folder.root, "plans.json").apply { writeText("{\"plans\": [") }

        assertEquals(PlanBook(), PlanStore(file).load())
        assertEquals("{\"plans\": [", File(folder.root, "plans.json.illisible").readText())
    }

    @Test
    fun `un lien partage peut ne montrer que quelques semaines`() {
        assertEquals("https://k/s/plan/a", shareLink("https://k/s/plan/a", null))
        assertEquals("https://k/s/plan/a/semaines/2", shareLink("https://k/s/plan/a", 1..1))
        assertEquals("https://k/s/plan/a/semaines/2-4", shareLink("https://k/s/plan/a", 1..3))
    }
}
