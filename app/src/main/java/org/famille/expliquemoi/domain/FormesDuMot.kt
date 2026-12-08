package org.famille.expliquemoi.domain

/**
 * Les formes sous lesquelles jw.org peut connaître un mot. Le Lexique de la Bible range ses
 * définitions à l'infinitif et au singulier : « repentir » y est, « repenti » n'y est pas (vérifié
 * sur wol.jw.org le 29/09/2026). Sans ces variantes, un participe passé ou un pluriel restait
 * sans définition alors que le mot existait bien sous une autre forme.
 *
 * La liste n'est qu'une suite d'essais : une forme fausse (« amir » pour « amie ») ne trouve
 * rien, ou est écartée par le contrôle du titre (voir JwOrgSource.titreCorrespond).
 */
object FormesDuMot {

    /** Le mot d'abord, puis ses formes de base probables, sans doublon, au plus [max]. */
    fun candidates(mot: String, max: Int = 5): List<String> {
        val sansPronom = sansPronom(mot)
        val resultat = LinkedHashSet<String>()
        resultat += mot
        resultat += sansPronom
        // Un groupe de plusieurs mots (« royaume de Dieu ») ne se met pas à l'infinitif.
        if (' ' !in sansPronom) resultat += variantes(sansPronom)
        return resultat.filter { it.length >= 3 }.take(max)
    }

    /** « se séparer » → « séparer », « s'appeler » → « appeler ». */
    fun sansPronom(mot: String): String =
        mot.replace(Regex("^(se |s['’])"), "").trim()

    private fun variantes(w: String): List<String> {
        val v = ArrayList<String>()
        fun ajouter(s: String) { if (s.length >= 4 && s != w) v += s }
        // Pluriel et féminin pluriel : « repentis » → « repenti », « saintes » → « sainte ».
        val singulier = if (w.endsWith("s") || w.endsWith("x")) w.dropLast(1) else w
        ajouter(singulier)
        val b = singulier
        when {
            b.endsWith("ée") -> ajouter(b.dropLast(2) + "er")
            b.endsWith("é") -> ajouter(b.dropLast(1) + "er")
            b.endsWith("ie") -> { ajouter(b.dropLast(2) + "ir"); ajouter(b.dropLast(1)) }
            b.endsWith("i") -> ajouter(b + "r")
            b.endsWith("ue") -> ajouter(b.dropLast(2) + "re")
            b.endsWith("u") -> ajouter(b.dropLast(1) + "re")
            b.endsWith("e") -> ajouter(b.dropLast(1))
        }
        return v
    }
}
