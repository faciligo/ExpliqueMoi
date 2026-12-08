package org.famille.expliquemoi

import org.famille.expliquemoi.data.gemini.GeminiExplainer
import org.famille.expliquemoi.data.jworg.JwOrgSource
import org.famille.expliquemoi.domain.ExplainUseCase
import org.famille.expliquemoi.domain.MotsDuTexte
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TexteDuJourTest {

    private fun jsonDuJour() =
        javaClass.classLoader!!.getResource("texte_du_jour_2026-10-05.json")!!.readText()

    @Test
    fun `le JSON du 5 octobre donne la date, le verset, le commentaire et la source`() {
        val t = JwOrgSource.parseTexteDuJour(jsonDuJour())
        assertNotNull(t)
        t!!
        assertEquals("Lundi 5 octobre", t.dateTitre)
        assertTrue(t.verset.joinToString("") { it.texte }.startsWith("Celui qui examine les cœurs"))
        assertEquals(1, t.paragraphes.size)
        assertEquals("w24.08 10 § 7", t.source)
        assertTrue(t.url.startsWith("https://wol.jw.org/fr/wol/d/r30/lp-f/1102026209"))
    }

    @Test
    fun `la source est retiree du paragraphe et les references ne se touchent pas`() {
        val t = JwOrgSource.parseTexteDuJour(jsonDuJour())!!
        val paragraphe = t.paragraphes.single()
        val plein = paragraphe.joinToString("") { it.texte }
        assertFalse(plein.contains("w24.08"))
        assertTrue(plein.trimEnd().endsWith("péchés graves."))

        val intouchables = paragraphe.filter { !it.touchable }.joinToString(" ") { it.texte }
        assertTrue(intouchables.contains("Osée 3:1"))
        assertTrue(intouchables.contains("Prov. 16:2"))
        assertTrue(t.verset.any { !it.touchable && it.texte.contains("Prov. 17:3") })
    }

    @Test
    fun `la lecture a voix haute commence par la date et ne contient pas la source`() {
        val t = JwOrgSource.parseTexteDuJour(jsonDuJour())!!
        assertTrue(t.pourLecture().startsWith("Lundi 5 octobre"))
        assertFalse(t.pourLecture().contains("w24.08"))
        assertFalse(t.pourAnalyse().contains("Lundi 5 octobre"))
    }

    @Test
    fun `un JSON sans texte du jour donne null`() {
        assertEquals(null, JwOrgSource.parseTexteDuJour("{\"items\":[{\"caption\":\"w26\",\"content\":\"<p>rien</p>\"}]}"))
    }

    @Test
    fun `l'elision est retiree du debut des mots`() {
        assertEquals("adultère", MotsDuTexte.sansElision("l’adultère"))
        assertEquals("amour", MotsDuTexte.sansElision("L'amour"))
        assertEquals("il", MotsDuTexte.sansElision("qu’il"))
        assertEquals("aujourd’hui", MotsDuTexte.sansElision("aujourd’hui"))
        assertEquals("jéhovah", MotsDuTexte.cle("Jéhovah"))
    }

    @Test
    fun `le texte est decoupe en mots avec leurs apostrophes`() {
        val mots = MotsDuTexte.MOT.findAll("Gomèr, l’a quitté (Osée 3:1) peut-être.").map { it.value }.toList()
        assertEquals(listOf("Gomèr", "l’a", "quitté", "Osée", "peut-être"), mots)
    }

    @Test
    fun `la normalisation d'un mot elide donne la cle du cache`() {
        assertEquals("adultère", ExplainUseCase.normaliser("l’adultère,"))
    }

    @Test
    fun `seuls les mots reellement presents dans le texte sont gardes`() {
        val texte = "Il offre son pardon à celle qui se livre à l’adultère. Ils se repentent."
        val reponse = "- adultère\n2. Repentent\nabsent\n« pardon »\nadultère\nà"
        assertEquals(
            listOf("adultère", "repentent", "pardon"),
            GeminiExplainer.analyserMotsDifficiles(reponse, texte),
        )
    }
}
