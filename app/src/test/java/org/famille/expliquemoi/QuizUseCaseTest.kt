package org.famille.expliquemoi

import kotlinx.coroutines.runBlocking
import org.famille.expliquemoi.data.cache.MotDao
import org.famille.expliquemoi.data.cache.MotExplique
import org.famille.expliquemoi.domain.Preparation
import org.famille.expliquemoi.domain.QuizUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Dao en mémoire : le quiz ne dépend que de l'interface, pas de Room. */
private class FauxDao(vararg mots: MotExplique) : MotDao {
    val lignes = mots.associateBy { it.mot }.toMutableMap()

    private fun lesRevisables() =
        lignes.values.filter { it.vu == 1 && it.mode !in setOf("T", "R") && it.explication.isNotEmpty() }

    override suspend fun marquerVu(mot: String) {
        lignes[mot]?.let { if (it.vu == 0) lignes[mot] = it.copy(vu = 1) }
    }

    override suspend fun recentsDefinis(limite: Int) = lesRevisables().sortedByDescending { it.date }.take(limite)
    override suspend fun marquerRefus(message: String) {
        lignes.replaceAll { _, m -> if (m.mode == "A" && m.explication == message) m.copy(mode = "R") else m }
    }

    override suspend fun trouver(mot: String) = lignes[mot]
    override suspend fun enregistrer(m: MotExplique) { lignes[m.mot] = m }
    override suspend fun recents(limite: Int) = lignes.values.sortedByDescending { it.date }.take(limite)
    override suspend fun compterDepuis(depuis: Long) = lignes.values.count { it.date >= depuis }
    override suspend fun revisables() = lesRevisables().sortedByDescending { it.date }
    override suspend fun compterRevisables() = lesRevisables().size
    override suspend fun aRevoir(maintenant: Long, limite: Int) =
        lesRevisables().filter { it.prochaineRevision <= maintenant }.sortedBy { it.prochaineRevision }.take(limite)
    override suspend fun supprimer(mot: String) { lignes.remove(mot) }
    override suspend fun toutSupprimer() { lignes.clear() }
}

class QuizUseCaseTest {

    private fun mot(
        nom: String,
        explication: String = "Une explication pour $nom.",
        mode: String = "A",
        revision: Long = 0,
        vu: Int = 1,
    ) = MotExplique(nom, explication, null, mode, date = 1_000, prochaineRevision = revision, vu = vu)

    private val maintenant = 1_000_000L

    @Test
    fun `sous trois mots il n'y a rien a reviser`() = runBlocking {
        val dao = FauxDao(mot("repentir"), mot("juste"))
        assertTrue(QuizUseCase(dao) { maintenant }.preparer() is Preparation.PasAssezDeMots)
    }

    @Test
    fun `un mot prepare mais jamais ouvert n'est pas a reviser`() = runBlocking {
        val dao = FauxDao(mot("a1"), mot("b1"), mot("c1", vu = 0))
        assertEquals(2, dao.compterRevisables())
        dao.marquerVu("c1")
        assertEquals(3, dao.compterRevisables())
    }

    @Test
    fun `les mots du mode Temoin ne comptent pas`() = runBlocking {
        val dao = FauxDao(mot("a1"), mot("b1"), mot("temoin", explication = "", mode = "T"))
        assertTrue(QuizUseCase(dao) { maintenant }.preparer() is Preparation.PasAssezDeMots)
        assertEquals(2, dao.compterRevisables())
    }

    @Test
    fun `une question a trois choix dont la bonne reponse`() = runBlocking {
        val dao = FauxDao(mot("repentir"), mot("ancien"), mot("berger"))
        val p = QuizUseCase(dao) { maintenant }.preparer() as Preparation.Prete
        assertTrue(p.questions.isNotEmpty())
        for (q in p.questions) {
            assertEquals(3, q.choix.size)
            assertTrue(q.bonneReponse in 0..2)
        }
    }

    @Test
    fun `sans mot a revoir on revise quand meme et on le dit`() = runBlocking {
        val loin = maintenant + TimeUnit.DAYS.toMillis(5)
        val dao = FauxDao(mot("a1", revision = loin), mot("b1", revision = loin), mot("c1", revision = loin))
        val p = QuizUseCase(dao) { maintenant }.preparer() as Preparation.Prete
        assertTrue(p.revisionAnticipee)
        assertEquals(3, p.questions.size)
    }

    @Test
    fun `des mots a revoir ne sont pas signales comme revision anticipee`() = runBlocking {
        val dao = FauxDao(mot("a1"), mot("b1"), mot("c1"))
        val p = QuizUseCase(dao) { maintenant }.preparer() as Preparation.Prete
        assertFalse(p.revisionAnticipee)
    }

    @Test
    fun `une bonne reponse monte de boite et espace la revision`() = runBlocking {
        val dao = FauxDao(mot("a1"), mot("b1"), mot("c1"))
        val quiz = QuizUseCase(dao) { maintenant }
        val q = (quiz.preparer() as Preparation.Prete).questions.first()
        assertTrue(quiz.repondre(q, q.bonneReponse))
        val apres = dao.lignes.getValue(q.mot.mot)
        assertEquals(2, apres.boite)
        assertEquals(1, apres.reussites)
        assertEquals(maintenant + TimeUnit.DAYS.toMillis(3), apres.prochaineRevision)
    }

    @Test
    fun `une mauvaise reponse revient en boite un et revient demain`() = runBlocking {
        val avance = mot("a1").copy(boite = 3)
        val dao = FauxDao(avance, mot("b1"), mot("c1"))
        val quiz = QuizUseCase(dao) { maintenant }
        val q = (quiz.preparer() as Preparation.Prete).questions.first { it.mot.mot == "a1" }
        assertFalse(quiz.repondre(q, (q.bonneReponse + 1) % 3))
        val apres = dao.lignes.getValue("a1")
        assertEquals(1, apres.boite)
        assertEquals(1, apres.echecs)
        assertEquals(maintenant + TimeUnit.DAYS.toMillis(1), apres.prochaineRevision)
    }

    @Test
    fun `le mot est masque dans son explication, formes flechies comprises`() {
        assertEquals(
            "Quand on se … vraiment, on regrette.",
            QuizUseCase.masquer("Quand on se repent vraiment, on regrette.", "repentir"),
        )
    }

    @Test
    fun `une expression est masquee mot par mot sans toucher aux petits mots`() {
        val masque = QuizUseCase.masquer("Le royaume de Dieu est un gouvernement.", "royaume de Dieu")
        assertEquals("Le … de … est un gouvernement.", masque)
    }

    @Test
    fun `un mot de trois lettres n'est masque qu'en entier`() {
        assertEquals(
            "Il … resté seul, c'… vrai.",
            QuizUseCase.masquer("Il est resté seul, c'est vrai.", "est"),
        )
    }

    @Test
    fun `les mots sans definition ne sont pas dans les derniers mots`() = runBlocking {
        val message = "Demande à un Témoin de t'expliquer avec le texte de jw.org."
        val dao = FauxDao(
            mot("repentir"),
            mot("temoin", explication = "", mode = "T"),
            mot("refuse", explication = message, mode = "R"),
            mot("ancien refus", explication = message, mode = "A"),
        )
        dao.marquerRefus(message)
        assertEquals(listOf("repentir"), dao.recentsDefinis(20).map { it.mot })
    }

    @Test
    fun `les intervalles grandissent avec la boite`() {
        assertEquals(TimeUnit.DAYS.toMillis(1), QuizUseCase.intervalle(1))
        assertEquals(TimeUnit.DAYS.toMillis(3), QuizUseCase.intervalle(2))
        assertEquals(TimeUnit.DAYS.toMillis(7), QuizUseCase.intervalle(3))
    }
}
