package fr.antoninpamart.kadens.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Les zones du site (`App\Enum\TargetArea`), mêmes valeurs et mêmes libellés.
 * `short` tient dans une colonne de jour.
 */
@Serializable
enum class TargetArea(val label: String, val short: String) {
    @SerialName("chest") CHEST("Pectoraux", "Pecs"),
    @SerialName("back") BACK("Dos", "Dos"),
    @SerialName("shoulders") SHOULDERS("Épaules", "Épaules"),
    @SerialName("biceps") BICEPS("Biceps", "Biceps"),
    @SerialName("triceps") TRICEPS("Triceps", "Triceps"),
    @SerialName("quadriceps") QUADRICEPS("Quadriceps", "Quadri"),
    @SerialName("hamstrings") HAMSTRINGS("Ischio-jambiers", "Ischios"),
    @SerialName("glutes") GLUTES("Fessiers", "Fessiers"),
    @SerialName("calves") CALVES("Mollets", "Mollets"),
    @SerialName("abs") ABS("Abdominaux", "Abdos"),
    @SerialName("obliques") OBLIQUES("Obliques", "Obliques"),
    @SerialName("lower_back") LOWER_BACK("Lombaires", "Lomb."),
    @SerialName("traps") TRAPS("Trapèzes", "Trap."),
    @SerialName("forearms") FOREARMS("Avant-bras", "Av.-bras"),
    @SerialName("adductors") ADDUCTORS("Adducteurs", "Adduct."),
    @SerialName("shins") SHINS("Tibias", "Tibias"),
    @SerialName("full_body") FULL_BODY("Corps entier", "Corps"),
}
