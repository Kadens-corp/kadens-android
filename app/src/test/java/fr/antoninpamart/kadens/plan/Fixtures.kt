package fr.antoninpamart.kadens.plan

import fr.antoninpamart.kadens.plan.model.Activity
import fr.antoninpamart.kadens.plan.model.Block
import fr.antoninpamart.kadens.plan.model.DoneExercise
import fr.antoninpamart.kadens.plan.model.EffortType
import fr.antoninpamart.kadens.plan.model.Exercise
import fr.antoninpamart.kadens.plan.model.Planned
import fr.antoninpamart.kadens.plan.model.OnCalendar
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.SessionStatus
import fr.antoninpamart.kadens.plan.model.SetLine
import fr.antoninpamart.kadens.plan.model.TargetArea

val BENCH = Exercise("bench", "Développé couché", "Bench press", areas = listOf(TargetArea.CHEST, TargetArea.TRICEPS), primary = listOf(TargetArea.CHEST))
val DEADLIFT = Exercise(
    "deadlift", "Soulevé de terre", "Deadlift",
    areas = listOf(TargetArea.GLUTES, TargetArea.HAMSTRINGS, TargetArea.BACK),
    primary = listOf(TargetArea.GLUTES, TargetArea.HAMSTRINGS),
)
val PUSHDOWN = Exercise("pushdown", "Extension triceps", areas = listOf(TargetArea.TRICEPS))
val LIBRARY = listOf(
    BENCH, DEADLIFT, PUSHDOWN,
    Exercise("run", "Course à pied", activity = Activity.RUNNING, areas = listOf(TargetArea.CALVES)),
    Exercise("bike", "Vélo", activity = Activity.CYCLING),
).associateBy { it.key }

fun gym(vararg sets: Pair<String, Int>) = Session(blocks = listOf(Block(sets.map { (key, count) -> Planned(key, sets = count, reps = 10) })))

fun run(meters: Int = 8000) = Session(blocks = listOf(Block(listOf(Planned("run", EffortType.DISTANCE, meters = meters)))))

/** Un exercice fait, une série par nombre de répétitions. `rank` : `null` s'il a été fait en plus. */
fun done(key: String, kg: Double?, vararg reps: Int, rank: Int? = 0) =
    DoneExercise(key, reps.size, reps.toList().groupingBy { it }.eachCount().maxBy { it.value }.key, kg, rank = rank, lines = reps.map { SetLine(reps = it, weightKg = kg) })

fun Session.doneWith(vararg done: DoneExercise) = copy(calendar = OnCalendar("2026-12-21", SessionStatus.DONE, done.toList()))

fun Session.missed() = copy(calendar = OnCalendar("2026-12-21", SessionStatus.MISSED))
