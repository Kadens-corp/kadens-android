package fr.antoninpamart.kadens.plan

import fr.antoninpamart.kadens.plan.data.PlanStore
import fr.antoninpamart.kadens.plan.data.library
import fr.antoninpamart.kadens.plan.data.parsePlanning
import fr.antoninpamart.kadens.plan.data.savedSessions
import fr.antoninpamart.kadens.plan.model.*
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlanTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val bench = Exercise(
        "bench", "Développé couché", "Bench press",
        areas = listOf(TargetArea.CHEST, TargetArea.TRICEPS), primary = listOf(TargetArea.CHEST),
    )
    private val deadlift = Exercise(
        "deadlift", "Soulevé de terre", "Deadlift",
        areas = listOf(TargetArea.GLUTES, TargetArea.HAMSTRINGS, TargetArea.BACK),
        primary = listOf(TargetArea.GLUTES, TargetArea.HAMSTRINGS),
    )
    private val pushdown = Exercise("pushdown", "Extension triceps", null, listOf(TargetArea.TRICEPS), listOf(TargetArea.TRICEPS))
    private val library = listOf(bench, deadlift, pushdown).associateBy { it.key }

    private fun gym(vararg sets: Pair<String, Int>) =
        GymSession(exercises = sets.map { PlannedExercise(it.first, it.second) })

    @Test
    fun `une serie vaut 1 pour chaque principal et un demi pour un secondaire`() {
        val sets = muscleSets(listOf(gym("bench" to 3, "deadlift" to 4)), library)

        assertEquals(
            mapOf(
                TargetArea.CHEST to 3.0, TargetArea.TRICEPS to 1.5,
                TargetArea.GLUTES to 4.0, TargetArea.HAMSTRINGS to 4.0, TargetArea.BACK to 2.0,
            ),
            sets,
        )
    }

    @Test
    fun `la teinte suit chaque serie puis plafonne`() {
        assertEquals(0f, loadIntensity(0.0))
        assertTrue(loadIntensity(3.0) > loadIntensity(1.5))
        assertEquals(1f, loadIntensity(20.0))
    }

    @Test
    fun `corriger une semaine recopiee ne touche pas les autres`() {
        val run = simpleRun(10_000)
        val plan = Plan(name = "Test", weeks = List(4) { Week() })
            .updateWeek(0) { it.addSession(2, run) }
            .repeatWeek(from = 0, count = 2)

        val copy = plan.weeks[1].days[2].single() as RunSession
        assertNotEquals(run.id, copy.id)
        assertTrue(plan.weeks[3].isEmpty)

        val edited = plan.updateWeek(1) { it.replaceSession(simpleRun(14_000).copy(id = copy.id)) }
        assertEquals(listOf(10.0, 14.0, 10.0, 0.0), edited.weeks.map { runKm(it.sessions) })
    }

    @Test
    fun `deplacer une seance la garde entiere`() {
        val first = simpleRun()
        val second = simpleRun()
        val week = Week().addSession(0, first).addSession(0, second)

        assertEquals(week, week.moveSession(first.id, 0))
        val moved = week.moveSession(first.id, 5)
        assertEquals(listOf<Session>(second), moved.days[0])
        assertEquals(listOf<Session>(first), moved.days[5])
    }

    @Test
    fun `le titre suit les muscles principaux`() {
        // Les triceps ne sont que secondaires au développé couché.
        assertEquals("Pectoraux", gymTitle(gym("bench" to 4), library))
        assertEquals("Triceps, pectoraux", gymTitle(gym("bench" to 4, "pushdown" to 3), library))
        assertEquals("Push", gymTitle(gym("bench" to 4).copy(title = " Push "), library))
    }

    @Test
    fun `la recherche ignore accents et ordre et met les principaux devant`() {
        assertEquals(listOf(bench), searchExercises(library.values, "couche developpe", null))
        assertEquals(listOf(bench), searchExercises(library.values, "bench", null))
        assertEquals(listOf(pushdown, bench), searchExercises(library.values, "", TargetArea.TRICEPS))
    }

    @Test
    fun `les plus souvent faits passent devant`() {
        val habits = listOf(bench.copy(timesDone = 3), deadlift.copy(timesDone = 40), pushdown.copy(timesDone = 12))

        assertEquals(listOf("deadlift", "pushdown", "bench"), searchExercises(habits, "", null).map { it.key })
        // Un muscle choisi : le principal d'abord, l'habitude ensuite.
        assertEquals(listOf("pushdown", "bench"), searchExercises(habits, "", TargetArea.TRICEPS).map { it.key })
    }

    @Test
    fun `une course compte ses tours, et dit ce qu'elle ne sait pas convertir`() {
        val session = RunSession(
            blocks = listOf(
                RunBlock(listOf(RunStep(seconds = 360, zone = 1)), role = BlockRole.WARMUP),
                RunBlock(listOf(RunStep(seconds = 300, pace = 300), RunStep(seconds = 120)), rounds = 3),
                RunBlock(listOf(RunStep(meters = 2000))),
            ),
        )

        assertEquals(5.0, runKm(listOf(session)), 1e-9)
        assertEquals(360 + 3 * 120, runSecondsWithoutKm(listOf(session)))
        assertEquals("6 min Z1, 3 × (5 min à 5:00 + 2 min), 2 km", describe(session))
    }

    @Test
    fun `refaire une seance d'autres jours donne des copies independantes`() {
        val session = gym("bench" to 4)
        val week = Week().addSession(0, session).copySession(session.id, listOf(2, 4))

        assertEquals(listOf(1, 0, 1, 0, 1, 0, 0), week.days.map { it.size })
        assertEquals(3, week.sessions.map { it.id }.toSet().size)
    }

    @Test
    fun `l'evolution compare a la derniere fois, meme avec une semaine sautee`() {
        fun week(vararg planned: PlannedExercise) = Week().addSession(0, GymSession(exercises = planned.toList()))
        val plan = Plan(
            name = "Force",
            weeks = listOf(
                week(PlannedExercise("bench", 4, 8, 80.0)),
                Week(),
                week(PlannedExercise("bench", 4, 8, 82.5)),
                week(PlannedExercise("bench", 4, 6, 82.5)),
                week(PlannedExercise("bench", 4, 6, 82.5)),
            ),
        )

        val trend = plan.exerciseTrends(library).single()

        assertEquals(listOf("80 kg", null, "82,5 kg", "82,5 kg", "82,5 kg"), trend.cells.map { it?.value })
        assertEquals(listOf(null, null, "+2,5 kg", "−2 reps", null), trend.cells.map { it?.change })
        assertEquals(0 to PlannedExercise("bench", 4, 8, 80.0), plan.liftBefore(2, "bench"))
        assertEquals(2560.0, tonnage(plan.weeks[0].sessions), 1e-9)
    }

    @Test
    fun `les anciennes courses deviennent des seances nommees`() {
        val file = File(folder.root, "plans.json").apply {
            writeText(
                """{"plans":[{"id":"p","name":"Trail","weeks":[{"days":[[{"kind":"run","id":"a"}],[{"kind":"run","id":"b","type":"long","km":17.5}],[],[],[],[],[]]}]}],"currentId":"p"}""",
            )
        }

        val runs = PlanStore(file).load().current!!.weeks[0].sessions.map { it as RunSession }

        assertEquals(listOf("a", "b"), runs.map { it.id })
        assertEquals(listOf("Footing", "Sortie longue"), runs.map { it.title })
        assertEquals(listOf(8.0, 17.5), runs.map { runKm(listOf(it)) })
    }

    @Test
    fun `le compte Kadens donne la langue, les habitudes et les seances`() {
        val planning = parsePlanning(
            """
            {"exerciseLanguage":"en","bodySilhouette":"male","exercises":[
              {"id":1,"key":"squat","name":"Squat à la barre","nameEn":"Barbell squat","activity":"gym","targetAreas":["quadriceps","glutes"],"primaryAreas":["quadriceps"],"timesDone":77,
               "last":{"date":"2026-12-21","workingSets":4,"tonnageKg":2370,"topWeightKg":130,"sets":[{"type":"normal","count":1,"reps":2,"weightKg":130},{"type":"normal","count":3,"reps":6,"weightKg":115}]}},
              {"id":2,"key":null,"name":"Planche","nameEn":null,"activity":"mobility","targetAreas":[],"primaryAreas":[],"timesDone":0,"last":null},
              {"id":3,"key":"run","name":"Course","nameEn":"Run","activity":"running","targetAreas":[],"primaryAreas":[],"timesDone":0,"last":null},
              {"id":4,"key":"bike","name":"Vélo","nameEn":"Bike","activity":"cycling","targetAreas":[],"primaryAreas":[],"timesDone":0,"last":null}],
             "workouts":[
              {"id":10,"title":"Lower","inLibrary":true,"timesDone":11,"blocks":[
                {"role":"warmup","rounds":1,"steps":[{"exerciseId":3,"type":"duration","sets":0,"durationSeconds":300}]},
                {"role":"main","rounds":2,"steps":[{"exerciseId":1,"type":"sets_reps","sets":2,"reps":6,"weightKg":115},{"exerciseId":2,"type":"sets_time","sets":1,"durationSeconds":45}]}]},
              {"id":11,"title":"Séance côte","inLibrary":true,"timesDone":0,"blocks":[
                {"role":"main","rounds":3,"steps":[{"exerciseId":3,"type":"duration","sets":0,"durationSeconds":600,"intensityZone":"z3"}]}]},
              {"id":12,"title":"Sortie vélo","inLibrary":true,"timesDone":3,"blocks":[
                {"role":"main","rounds":1,"steps":[{"exerciseId":4,"type":"duration","sets":0,"durationSeconds":3600}]}]}]}
            """,
        )

        val shelf = planning.library()
        assertEquals(setOf("squat", "id:2"), shelf.keys)
        assertEquals("Barbell squat", shelf.getValue("squat").name)
        assertEquals("Planche", shelf.getValue("id:2").name)
        // Les séries habituelles, pas l'essai lourd.
        assertEquals(LastTime("2026-12-21", 4, 6, 115.0, null), shelf.getValue("squat").last)
        assertEquals(1, searchExercises(shelf.values, "squat a la barre", null).size)

        val (lower, hills) = planning.savedSessions()
        assertEquals(1, lower.leftOut)
        assertEquals(
            listOf(PlannedExercise("squat", 4, 6, 115.0), PlannedExercise("id:2", 2, seconds = 45)),
            (lower.session as GymSession).exercises,
        )
        assertEquals("3 × 10 min Z3", describe(hills.session as RunSession))
        assertEquals(2, planning.savedSessions().size)
    }

    @Test
    fun `les plans survivent a l'enregistrement`() {
        val plan = Plan(name = "Trail", weeks = listOf(Week().addSession(1, GymSession(exercises = listOf(PlannedExercise("bench", 5, 5, 82.5)))).addSession(6, simpleRun(18_000).copy(title = "Sortie longue"))))
        val book = PlanBook(listOf(plan), plan.id)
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
}
