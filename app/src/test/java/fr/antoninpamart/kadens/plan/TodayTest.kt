package fr.antoninpamart.kadens.plan

import fr.antoninpamart.kadens.plan.model.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Un plan s'ouvre là où on en est. */
class TodayTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val filled = Week().addSession(0, gym("bench" to 3))
    private val placed = Plan("Force", List(3) { filled }, server = OnServer("r", startsOn = monday.toString()))

    @Test
    fun `un plan au calendrier s'ouvre sur la semaine en cours`() {
        assertEquals(0, placed.openingWeek(monday))
        assertEquals(0, placed.openingWeek(monday.plusDays(6)))
        assertEquals(1, placed.openingWeek(monday.plusDays(7)))
        assertEquals(1, placed.weekAt(monday.plusDays(8)))
    }

    @Test
    fun `avant le depart la premiere semaine, apres la fin la derniere`() {
        assertEquals(0, placed.openingWeek(monday.minusDays(1)))
        assertEquals(2, placed.openingWeek(monday.plusDays(21)))
        // Aucune des deux n'est « en cours ».
        assertNull(placed.weekAt(monday.minusDays(1)))
        assertNull(placed.weekAt(monday.plusDays(21)))
    }

    @Test
    fun `sans dates, la derniere semaine remplie`() {
        val plan = Plan("Force", listOf(filled, filled, Week(), Week()))

        assertEquals(1, plan.openingWeek(monday))
        assertNull(plan.weekAt(monday))
        assertEquals(0, Plan("Vide", List(4) { Week() }).openingWeek(monday))
        // Une date illisible ne doit pas empêcher d'ouvrir le plan.
        assertEquals(1, plan.copy(server = OnServer("r", startsOn = "?")).openingWeek(monday))
    }

    @Test
    fun `un plan sans dates ou pas commence n'a pas de suivi`() {
        assertFalse(placed.copy(server = null).hasStarted(monday))
        assertFalse(placed.hasStarted(monday.minusDays(1)))
        assertTrue(placed.hasStarted(monday))
        assertTrue(placed.hasStarted(monday.plusDays(90)))
    }

    @Test
    fun `une seance passee sans rien de note se signale, pas celle du jour`() {
        val session = gym("bench" to 3).copy(calendar = OnCalendar(monday.toString(), SessionStatus.PLANNED))

        assertEquals(FollowState.UNLOGGED, session.followState(monday.plusDays(1)))
        assertEquals(FollowState.COMING, session.followState(monday))
        assertEquals(FollowState.DONE, session.doneWith().followState(monday.plusDays(1)))
        assertEquals(FollowState.MISSED, session.missed().followState(monday.plusDays(1)))
        // Ajoutée au plan, pas encore envoyée : elle n'a pas de date.
        assertEquals(FollowState.COMING, gym("bench" to 3).followState(monday.plusDays(1)))
    }

    @Test
    fun `la prochaine est la meme seance, pas encore passee`() {
        val push = gym("bench" to 3).copy(lineage = "push")
        val weeks = listOf(push.doneWith(), push.missed(), push, push).map { Week().addSession(0, it.copy(id = newId())).addSession(1, gym("deadlift" to 3)) }
        val plan = Plan("Force", weeks)
        fun at(week: Int) = plan.weeks[week].days[0].single()

        assertEquals(2 to at(2), plan.nextLike(at(0)))
        assertEquals(3 to at(3), plan.nextLike(at(2)))
        assertNull(plan.nextLike(at(3)))
    }
}
