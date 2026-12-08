package org.famille.expliquemoi

import org.famille.expliquemoi.domain.ExplainUseCase
import org.junit.Assert.assertEquals
import org.junit.Test

class MotsDeTest {

    @Test
    fun `se reste avec son verbe`() {
        assertEquals(
            listOf("Ils", "vont", "se séparer", "demain"),
            ExplainUseCase.motsDe("Ils vont se séparer demain."),
        )
    }

    @Test
    fun `une selection de se et du verbe donne un seul morceau`() {
        assertEquals(listOf("se séparer"), ExplainUseCase.motsDe("se séparer"))
    }

    @Test
    fun `se en fin de phrase reste seul`() {
        assertEquals(listOf("Il", "faut", "se"), ExplainUseCase.motsDe("Il faut se"))
    }

    @Test
    fun `nous et vous ne sont pas colles`() {
        assertEquals(listOf("Il", "nous", "aide"), ExplainUseCase.motsDe("Il nous aide"))
    }

    @Test
    fun `une elision reste un seul mot`() {
        assertEquals(listOf("Elle", "s'appelle", "Léa"), ExplainUseCase.motsDe("Elle s'appelle Léa"))
    }
}
