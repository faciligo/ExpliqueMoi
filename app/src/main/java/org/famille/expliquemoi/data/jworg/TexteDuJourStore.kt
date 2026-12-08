package org.famille.expliquemoi.data.jworg

import android.content.SharedPreferences

/**
 * Garde le texte du jour (et ses mots difficiles) sur le téléphone, pour le rouvrir
 * tout de suite et le lire sans Internet. Un seul jour est conservé : le plus récent.
 */
class TexteDuJourStore(private val prefs: SharedPreferences) {

    fun lire(cle: String): Pair<String, String>? {
        if (prefs.getString(CLE, null) != cle) return null
        val brut = prefs.getString(BRUT, null) ?: return null
        return brut to prefs.getString(URL, "").orEmpty()
    }

    fun ecrire(cle: String, brut: String, url: String) {
        val memeJour = prefs.getString(CLE, null) == cle
        prefs.edit().putString(CLE, cle).putString(BRUT, brut).putString(URL, url)
            .apply { if (!memeJour) remove(MOTS) }
            .apply()
    }

    /** Null = pas encore calculés ; liste vide = calculés, aucun mot difficile. */
    fun motsDifficiles(cle: String): List<String>? {
        if (prefs.getString(CLE, null) != cle) return null
        val v = prefs.getString(MOTS, null) ?: return null
        return v.split("\n").filter { it.isNotBlank() }
    }

    fun ecrireMots(cle: String, mots: List<String>) {
        if (prefs.getString(CLE, null) != cle) return
        prefs.edit().putString(MOTS, mots.joinToString("\n")).apply()
    }

    private companion object {
        const val CLE = "cle"
        const val BRUT = "brut"
        const val URL = "url"
        const val MOTS = "mots"
    }
}
