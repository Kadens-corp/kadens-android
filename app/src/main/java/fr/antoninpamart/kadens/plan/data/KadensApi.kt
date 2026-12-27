package fr.antoninpamart.kadens.plan.data

import fr.antoninpamart.kadens.plan.model.Exercise
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.SavedSession
import java.io.IOException

/** Un refus du serveur, déjà dit pour l'utilisateur. */
open class KadensException(message: String, val loggedOut: Boolean = false) : IOException(message)

/** Le serveur a une version plus récente que celle dont on est parti. */
class ConflictException : KadensException("Modifié sur le site depuis la dernière mise à jour.")

class GoneException : KadensException("N'existe plus sur le site.")

/** Le site refuse ce contenu-là. Le reste peut partir. */
open class RefusedException(message: String) : KadensException(message)

/** Ce qu'on envoie appartient à quelqu'un d'autre : un athlète qu'on ne suit plus, un autre compte. */
class ForbiddenException : RefusedException("tu n'as plus accès à cet élément sur le site.")

/** Ce que le site sait faire pour l'app. `docs/api-mobile.md` §6.14 et suivants du dépôt du site. */
interface KadensApi {
    /** `athlete` : la même chose, vue pour un athlète suivi. */
    fun planning(athlete: Int? = null): Planning

    fun plan(id: String): Plan
    fun putPlan(plan: Plan): Plan
    fun deletePlan(id: String)
    fun schedulePlan(id: String, startsOn: String): Plan
    fun clearPlan(id: String): Plan
    fun sharePlan(id: String, open: Boolean): Plan
    fun givePlan(id: String, athlete: Int, keep: Boolean)

    fun session(id: String): SavedSession
    fun putSession(saved: SavedSession): SavedSession
    fun deleteSession(id: String)
    fun scheduleSession(id: String, date: String, done: Boolean)
    fun shareSession(id: String, open: Boolean): SavedSession
    fun giveSession(id: String, athlete: Int)

    fun putExercise(exercise: Exercise)
    fun putExerciseImage(key: String, jpeg: ByteArray)

    /** Le lien d'abonnement à mettre dans un agenda. */
    fun renewFeed(): String

    fun exportPlan(id: String): ByteArray
    fun exportSession(id: String): ByteArray
}
