package org.famille.expliquemoi.domain

/** Découpage d'un texte en mots touchables, et retrait de l'élision (« l’adultère » → « adultère »). */
object MotsDuTexte {
    /** Un mot, avec ses traits d'union et apostrophes internes (droite ou typographique). */
    val MOT = Regex("\\p{L}+(?:[-'’]\\p{L}+)*")

    private val ELISION =
        Regex("(?<!\\p{L})(?:[ldjmtsnc]|qu|jusqu|lorsqu|puisqu|quoiqu)['’](?=\\p{L})", RegexOption.IGNORE_CASE)

    /** « l’adultère » → « adultère » ; « aujourd’hui » reste entier. */
    fun sansElision(texte: String): String = texte.replace(ELISION, "")

    /** Clé de comparaison d'un mot : sans élision, en minuscules. */
    fun cle(mot: String): String = sansElision(mot).lowercase()
}
