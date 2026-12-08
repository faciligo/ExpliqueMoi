package org.famille.expliquemoi.domain

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import org.famille.expliquemoi.data.cache.MotDao
import org.famille.expliquemoi.data.cache.MotExplique
import org.famille.expliquemoi.data.gemini.ErreurIa
import org.famille.expliquemoi.data.gemini.GeminiExplainer
import org.famille.expliquemoi.data.gemini.ReponseIa
import org.famille.expliquemoi.data.jworg.JwOrgSource
import org.famille.expliquemoi.data.jworg.SourceJwOrg
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Ce que l'écran affiche à l'enfant. */
sealed class Explication {
    /**
     * Étape en cours, émise pour occuper l'attente : chercher sur jw.org puis faire
     * simplifier le texte prend cinq à quinze secondes, et l'enfant restait devant un
     * « Je cherche… » immobile sans savoir où on en était.
     */
    data class Etape(val quoi: Quoi, val precision: String? = null) : Explication() {
        enum class Quoi { RECHERCHE_JWORG, SOURCE_TROUVEE, SIMPLIFICATION, VERIFICATION }
    }

    data class Enfant(val mot: String, val texte: String, val sourceUrl: String?) : Explication()
    data class DemanderAUnTemoin(val mot: String, val urlRecherche: String) : Explication()
    /** [detail] n'est affiché que dans les builds debug, pour diagnostiquer sans adb. */
    data class Erreur(val genre: Genre, val detail: String? = null) : Explication() {
        enum class Genre { MOT_VIDE, CLE_MANQUANTE, CLE_INVALIDE, TROP_DE_DEMANDES, PAS_INTERNET, AUTRE }
    }
}

/** Textes injectés dans les prompts (viennent de strings.xml). */
class Gabarits(
    val messageTemoinAvecTexte: String,
)

/**
 * Orchestration : cache → Lexique jw.org → reformulation (mode A) ; sinon le modèle classe le mot (mode B) ;
 * si théocratique sans source → recherche jw.org élargie ; sinon « Demande à un Témoin ».
 * Un mot théocratique n'est JAMAIS expliqué sans texte jw.org.
 */
class ExplainUseCase(
    private val jw: JwOrgSource,
    private val moteurFactory: () -> GeminiExplainer?,
    private val dao: MotDao,
    private val gabarits: Gabarits,
    private val maintenant: () -> Long = { System.currentTimeMillis() },
) {

    /**
     * Rien ne doit remonter jusqu'à l'écran : un plantage devant l'enfant est pire
     * qu'un message d'erreur. Tout est donc rattrapé, y compris le chargement des
     * classes du SDK et l'accès au cache.
     */
    fun expliquer(selection: String, prepare: Boolean = false): Flow<Explication> = flow {
        val mot = normaliser(selection)
        if (mot.isEmpty()) {
            emit(Explication.Erreur(Explication.Erreur.Genre.MOT_VIDE))
            return@flow
        }

        try {
            executer(mot, prepare)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErreurIa) {
            emit(
                Explication.Erreur(
                    when (e.genre) {
                        ErreurIa.Genre.CLE_INVALIDE -> Explication.Erreur.Genre.CLE_INVALIDE
                        ErreurIa.Genre.TROP_DE_DEMANDES -> Explication.Erreur.Genre.TROP_DE_DEMANDES
                        ErreurIa.Genre.PAS_INTERNET -> Explication.Erreur.Genre.PAS_INTERNET
                        ErreurIa.Genre.AUTRE -> Explication.Erreur.Genre.AUTRE
                    },
                    e.detail ?: diagnostic(e),
                )
            )
        } catch (e: IOException) {
            emit(Explication.Erreur(Explication.Erreur.Genre.PAS_INTERNET, diagnostic(e)))
        } catch (t: Throwable) {
            emit(Explication.Erreur(Explication.Erreur.Genre.AUTRE, diagnostic(t)))
        }
    }

    /**
     * Le pipeline, qui rend compte de chaque étape au fur et à mesure. Le collecteur
     * reçoit d'abord des [Explication.Etape], puis une seule explication finale.
     */
    private suspend fun FlowCollector<Explication>.executer(mot: String, prepare: Boolean) {
        dao.trouver(mot)?.let {
            // Un mot préparé en arrière-plan devient « vu » dès que l'enfant l'ouvre.
            if (!prepare) dao.marquerVu(mot)
            emit(depuisCache(it))
            return
        }

        val moteur = moteurFactory()
        if (moteur == null) {
            emit(Explication.Erreur(Explication.Erreur.Genre.CLE_MANQUANTE))
            return
        }

        // jw.org d'abord : c'est la source de référence, et cela évite un appel au modèle.
        // Le Lexique ne couvre pas tout (« évangélisateur » n'y figure pas), d'où le
        // second recours à la recherche jw.org, qui atteint l'Étude perspicace.
        emit(Explication.Etape(Explication.Etape.Quoi.RECHERCHE_JWORG, mot))
        val source = chercherSurJwOrg(mot)

        if (source != null) {
            // Dire où le texte a été trouvé : c'est l'information la plus utile de
            // l'attente, et elle apprend à l'enfant que l'explication vient de jw.org.
            emit(Explication.Etape(Explication.Etape.Quoi.SOURCE_TROUVEE, source.origine))
            emit(Explication.Etape(Explication.Etape.Quoi.SIMPLIFICATION))
            emit(reformuler(moteur, mot, source, prepare))
            return
        }

        // Aucun texte jw.org : le modèle n'a le droit d'expliquer que s'il s'agit d'un
        // mot courant. Refus, format inattendu ou mot théocratique → on ne risque rien.
        emit(Explication.Etape(Explication.Etape.Quoi.VERIFICATION))
        val c = moteur.classer(mot)
        if (c is ReponseIa.Classification && !c.theocratique && c.explication.isNotBlank()) {
            memoriser(mot, c.explication, null, "B", prepare)
            emit(Explication.Enfant(mot, c.explication, null))
            return
        }
        emit(demanderAUnTemoin(mot, prepare))
    }

    /**
     * Cherche le mot, puis ses formes de base (« repenti » → « repentir », « se séparer » →
     * « séparer »). Le mot exact garde le comportement d'avant ; une autre forme n'est acceptée
     * que si le titre trouvé est bien elle, pour ne pas prendre la définition d'un mot voisin.
     * Toujours et seulement jw.org : aucune autre source pour le vocabulaire théocratique.
     */
    private suspend fun chercherSurJwOrg(mot: String): SourceJwOrg? = coroutineScope {
        val formes = FormesDuMot.candidates(mot)
        // Les formes sont cherchées en même temps (avant, l'une après l'autre : jusqu'à cinq
        // pages à la suite), mais le choix garde l'ordre d'avant : la première forme valable gagne.
        val lexiques = formes.map { f -> async { jw.lexique(f) } }.awaitAll()
        for ((i, forme) in formes.withIndex()) {
            val s = lexiques[i] ?: continue
            if (forme == mot || JwOrgSource.titreCorrespond(s.titre, forme)) return@coroutineScope s
        }
        val recherches = formes.take(3).map { f -> async { jw.rechercheJwOrg(f) } }.awaitAll()
        recherches.firstNotNullOfOrNull { it }
    }

    /** Chaîne des causes + premières lignes de pile, tronquée pour tenir sur la feuille. */
    private fun diagnostic(t: Throwable): String {
        val causes = generateSequence<Throwable>(t) { e -> e.cause?.takeIf { it !== e } }
            .take(4)
            .joinToString("\n<- ") { "${it.javaClass.name}: ${it.message ?: "sans message"}" }
        val pile = t.stackTrace.take(4).joinToString("\n") { "  ${it.className}.${it.methodName}:${it.lineNumber}" }
        return "$causes\n$pile".take(700)
    }

    private suspend fun reformuler(moteur: GeminiExplainer, mot: String, source: SourceJwOrg, prepare: Boolean): Explication =
        when (val r = moteur.reformuler(mot, source)) {
            is ReponseIa.Texte -> {
                if (r.texte.isNotBlank()) {
                    memoriser(mot, r.texte, source.url, "A", prepare)
                    Explication.Enfant(mot, r.texte, source.url)
                } else {
                    refus(mot, source, prepare)
                }
            }
            else -> refus(mot, source, prepare)
        }

    /**
     * Pas de vraie définition (refus ou réponse vide) : on montre le message « Demande à un Témoin »
     * avec le lien jw.org, sans texte inventé. Mode « R » : ni dans « Mes derniers mots », ni à réviser.
     */
    private suspend fun refus(mot: String, source: SourceJwOrg, prepare: Boolean): Explication {
        val texte = gabarits.messageTemoinAvecTexte
        memoriser(mot, texte, source.url, "R", prepare)
        return Explication.Enfant(mot, texte, source.url)
    }

    private suspend fun demanderAUnTemoin(mot: String, prepare: Boolean): Explication {
        val url = jw.urlRechercheJwOrg(mot)
        memoriser(mot, "", url, "T", prepare)
        return Explication.DemanderAUnTemoin(mot, url)
    }

    private fun depuisCache(m: MotExplique): Explication =
        if (m.mode == "T") Explication.DemanderAUnTemoin(m.mot, m.sourceUrl ?: jw.urlRechercheJwOrg(m.mot))
        else Explication.Enfant(m.mot, m.explication, m.sourceUrl)

    private suspend fun memoriser(mot: String, texte: String, url: String?, mode: String, prepare: Boolean) {
        dao.enregistrer(MotExplique(mot, texte, url, mode, maintenant(), vu = if (prepare) 0 else 1))
    }

    companion object {
        /**
         * Les mots d'une expression, pour laisser l'enfant désigner celui qu'il veut
         * comprendre. Avant, une sélection de plusieurs mots était cherchée en bloc, et
         * la réponse mélangeait les définitions de deux ou trois mots à la fois.
         */
        fun motsDe(phrase: String): List<String> {
            val mots = phrase.split(Regex("[\\s\\p{P}\\p{S}&&[^'’-]]+"))
                .map { it.trim('\'', '’', '-') }
                .filter { it.isNotEmpty() }
            // « se » ne veut rien dire seul : il reste avec son verbe (« se séparer »). Ni « me »,
            // « te », « nous », « vous » : ce sont aussi des pronoms ordinaires (« il nous aide »).
            val groupes = ArrayList<String>()
            var i = 0
            while (i < mots.size) {
                val suivant = mots.getOrNull(i + 1)
                if (mots[i].equals("se", ignoreCase = true) && suivant != null) {
                    groupes += "${mots[i]} $suivant"
                    i += 2
                } else {
                    groupes += mots[i]
                    i += 1
                }
            }
            return groupes.filter { it.length >= 2 }.distinctBy { it.lowercase() }
        }

        /**
         * Vrai si l'expression entière mérite d'être proposée en plus de ses mots : le
         * Lexique de la Bible a ses propres entrées en plusieurs mots (« esprit saint »,
         * « royaume de Dieu »), qu'on perdrait en découpant toujours.
         */
        fun expressionProposable(phrase: String): Boolean = motsDe(phrase).size in 2..4

        /** Minuscules, ponctuation retirée, espaces réduits ; les accents sont conservés. */
        fun normaliser(selection: String): String =
            MotsDuTexte.sansElision(selection)
                .replace(Regex("[\\p{P}\\p{S}&&[^'’-]]"), " ")
                .replace(Regex("^[\\s'’-]+|[\\s'’-]+$"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .lowercase()
                .take(200)
    }
}
