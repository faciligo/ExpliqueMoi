package org.famille.expliquemoi

import org.famille.expliquemoi.domain.FormesDuMot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormesDuMotTest {

    @Test
    fun `le mot lui-meme reste le premier essai`() {
        assertEquals("repenti", FormesDuMot.candidates("repenti").first())
    }

    @Test
    fun `un participe en i essaie l'infinitif en ir`() {
        assertTrue("repentir" in FormesDuMot.candidates("repenti"))
    }

    @Test
    fun `un pluriel essaie le singulier puis l'infinitif`() {
        val c = FormesDuMot.candidates("repentis")
        assertTrue("repenti" in c)
        assertTrue("repentir" in c)
    }

    @Test
    fun `un participe en e accent essaie l'infinitif en er`() {
        assertTrue("pardonner" in FormesDuMot.candidates("pardonné"))
        assertTrue("pardonner" in FormesDuMot.candidates("pardonnées"))
    }

    @Test
    fun `un participe en u essaie l'infinitif en re`() {
        assertTrue("vendre" in FormesDuMot.candidates("vendu"))
    }

    @Test
    fun `se et son verbe essaient aussi le verbe seul`() {
        val c = FormesDuMot.candidates("se séparer")
        assertEquals("se séparer", c[0])
        assertTrue("séparer" in c)
    }

    @Test
    fun `une elision est retiree aussi`() {
        assertEquals("appeler", FormesDuMot.sansPronom("s'appeler"))
        assertEquals("appeler", FormesDuMot.sansPronom("s’appeler"))
    }

    @Test
    fun `un groupe de mots n'est pas mis a l'infinitif`() {
        assertEquals(listOf("royaume de dieu"), FormesDuMot.candidates("royaume de dieu"))
    }

    @Test
    fun `pas de doublon et pas plus de cinq essais`() {
        val c = FormesDuMot.candidates("repentis")
        assertEquals(c.size, c.toSet().size)
        assertTrue(c.size <= 5)
    }

    @Test
    fun `les formes trop courtes sont ecartees`() {
        assertFalse(FormesDuMot.candidates("ami").any { it.length < 3 })
    }
}
