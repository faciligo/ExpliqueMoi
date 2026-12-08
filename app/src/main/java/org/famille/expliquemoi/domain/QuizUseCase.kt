package org.famille.expliquemoi.domain

import org.famille.expliquemoi.data.cache.MotDao
import org.famille.expliquemoi.data.cache.MotExplique
import java.util.concurrent.TimeUnit

data class Question(val mot: MotExplique, val choix: List<String>, val bonneReponse: Int)

sealed class Preparation {
    data class Prete(val questions: List<Question>, val revisionAnticipee: Boolean) : Preparation()
    object PasAssezDeMots : Preparation()
}

/**
 * « Réviser mes mots » : le mot est donné, il faut reconnaître son explication parmi celles
 * d'autres mots déjà appris. Aucun appel à internet ni au modèle : les leurres sont les vraies
 * explications des autres mots (donc, comme elles, tirées de jw.org ou de mots courants).
 */
class QuizUseCase(
    private val dao: MotDao,
    private val maintenant: () -> Long = { System.currentTimeMillis() },
) {

    suspend fun preparer(taille: Int = 5): Preparation {
        val tous = dao.revisables()
        if (tous.size < MINIMUM) return Preparation.PasAssezDeMots

        val dus = dao.aRevoir(maintenant(), taille)
        // Aucun mot n'est encore à revoir : on repropose les derniers, pour que le bouton serve toujours.
        val aInterroger = if (dus.isNotEmpty()) dus else tous.take(taille)

        val questions = aInterroger.map { cible ->
            val leurres = tous.filter { it.mot != cible.mot }.shuffled().take(2)
            val propositions = (leurres + cible).shuffled()
            // Chaque proposition est masquée avec SON propre mot : n'en masquer qu'une
            // désignerait la bonne réponse aussi sûrement que de laisser le mot visible.
            val choix = propositions.map { masquer(it.explication, it.mot) }
            Question(cible, choix, propositions.indexOf(cible))
        }
        return Preparation.Prete(questions, revisionAnticipee = dus.isEmpty())
    }

    /** Enregistre la réponse et replanifie le mot ; renvoie vrai si c'était la bonne. */
    suspend fun repondre(question: Question, index: Int): Boolean {
        val correct = index == question.bonneReponse
        val m = question.mot
        val boite = if (correct) minOf(m.boite + 1, BOITE_MAX) else 1
        dao.enregistrer(
            m.copy(
                boite = boite,
                prochaineRevision = maintenant() + intervalle(boite),
                reussites = m.reussites + if (correct) 1 else 0,
                echecs = m.echecs + if (correct) 0 else 1,
            )
        )
        return correct
    }

    companion object {
        const val MINIMUM = 3
        private const val BOITE_MAX = 3
        private const val MASQUE = "…"

        /**
         * Remplace le mot par « … » dans son explication, formes fléchies comprises
         * (« creuser » masque aussi « creuse » et « creusé »), sinon la bonne réponse se
         * reconnaît sans rien avoir compris. Une expression (« royaume de Dieu », « se
         * repentir ») est masquée mot par mot ; les petits mots (« de », « se ») restent.
         */
        fun masquer(explication: String, mot: String): String {
            var texte = explication
            for (m in mot.trim().lowercase().split(Regex("[\\s'’]+"))) {
                val racine = if (m.length > 5) m.dropLast(2) else m
                if (racine.length < 3) continue
                // Un mot de 3 lettres (« est ») est cherché en entier : comme racine, il trouvait
                // aussi « reste », « modeste »… et trouait l'explication pour rien.
                val motif = if (racine.length == 3) "(?<!\\p{L})${Regex.escape(racine)}(?!\\p{L})"
                else "\\p{L}*${Regex.escape(racine)}\\p{L}*"
                texte = texte.replace(Regex("(?iu)$motif"), MASQUE)
            }
            return texte
        }

        fun intervalle(boite: Int): Long = when (boite) {
            1 -> TimeUnit.DAYS.toMillis(1)
            2 -> TimeUnit.DAYS.toMillis(3)
            else -> TimeUnit.DAYS.toMillis(7)
        }
    }
}
