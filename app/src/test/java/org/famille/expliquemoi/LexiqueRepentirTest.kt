package org.famille.expliquemoi

import org.famille.expliquemoi.data.jworg.JwOrgSource
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pages réelles de wol.jw.org (enregistrées le 29/09/2026) : le Lexique connaît « repentir »
 * mais pas « repenti ». Ce test garde la preuve du problème que FormesDuMot contourne.
 */
class LexiqueRepentirTest {

    private fun page(nom: String) =
        javaClass.classLoader!!.getResource(nom)!!.readText()

    @Test
    fun `repentir a une definition dans le Lexique`() {
        val s = JwOrgSource.parseLexique(page("wol_repentir.html"), "repentir")
        assertNotNull(s)
        assertTrue(s!!.texte.isNotBlank())
        assertTrue("le titre doit être « repentir » : ${s.titre}", JwOrgSource.titreCorrespond(s.titre, "repentir"))
    }

    @Test
    fun `repenti n'en a pas`() {
        assertNull(JwOrgSource.parseLexique(page("wol_repenti.html"), "repenti"))
    }
}
