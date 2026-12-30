package fr.antoninpamart.kadens.plan.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit

private fun day(iso: String): LocalDate? = runCatching { LocalDate.parse(iso.take(10)) }.getOrNull()

/** La semaine du plan où tombe `today`. `null` : le plan n'est pas au calendrier, pas commencé, ou fini. */
fun Plan.weekAt(today: LocalDate): Int? {
    val start = server?.startsOn?.let(::day) ?: return null

    return if (today < start) null else (ChronoUnit.DAYS.between(start, today) / Week.DAYS).toInt().takeIf { it in weeks.indices }
}

/**
 * La semaine sur laquelle un plan s'ouvre : celle en cours, la première s'il n'a pas
 * commencé, la dernière s'il est fini. Sans dates, la dernière remplie : c'est là
 * qu'on s'était arrêté d'écrire.
 */
fun Plan.openingWeek(today: LocalDate): Int {
    val start = server?.startsOn?.let(::day) ?: return weeks.indexOfLast { !it.isEmpty }.coerceAtLeast(0)

    return if (today < start) 0 else weekAt(today) ?: weeks.lastIndex
}

/** Le premier jour est arrivé : il y a un suivi à montrer. Un plan sans dates n'a rien de fait. */
fun Plan.hasStarted(today: LocalDate): Boolean = server?.startsOn?.let(::day)?.let { it <= today } == true

/** Où en est une séance dans le suivi. */
enum class FollowState(val label: String) {
    DONE("faite"),
    MISSED("ratée"),

    /** Son jour est passé, et personne n'a dit si elle a été faite ou ratée. */
    UNLOGGED("à noter"),
    COMING("à venir"),
}

fun Session.followState(today: LocalDate): FollowState = when {
    isDone -> FollowState.DONE
    isMissed -> FollowState.MISSED
    calendar != null && day(calendar.date)?.isBefore(today) == true -> FollowState.UNLOGGED
    else -> FollowState.COMING
}

/** La prochaine fois que la même séance revient, et sa semaine : c'est elle qu'on ajuste après coup. */
fun Plan.nextLike(session: Session): Pair<Int, Session>? {
    val later = weeks.flatMapIndexed { i, week -> week.sessions.map { i to it } }.dropWhile { it.second.id != session.id }.drop(1)

    return later.firstOrNull { (_, one) -> one.lineage == session.lineage && !one.isDone && !one.isMissed }
}
