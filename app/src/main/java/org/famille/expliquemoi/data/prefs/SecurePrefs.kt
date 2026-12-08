package org.famille.expliquemoi.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.famille.expliquemoi.data.gemini.GeminiExplainer

/** Clé API, code PIN et options, stockés chiffrés sur le téléphone. */
class SecurePrefs(context: Context) {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "expliquemoi_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var apiKey: String
        get() = prefs.getString(CLE_API, "").orEmpty()
        set(v) = prefs.edit().putString(CLE_API, v.trim()).apply()

    val aUneCle: Boolean get() = apiKey.isNotBlank()

    var modele: String
        get() = prefs.getString(MODELE, GeminiExplainer.MODELE_DEFAUT) ?: GeminiExplainer.MODELE_DEFAUT
        set(v) = prefs.edit().putString(MODELE, v).apply()

    var lectureAuto: Boolean
        get() = prefs.getBoolean(LECTURE_AUTO, true)
        set(v) = prefs.edit().putBoolean(LECTURE_AUTO, v).apply()

    var pin: String?
        get() = prefs.getString(PIN, null)
        set(v) = prefs.edit().putString(PIN, v).apply()

    /** Bonnes réponses d'affilée dans « Réviser mes mots », et le record. */
    var serie: Int
        get() = prefs.getInt(SERIE, 0)
        set(v) = prefs.edit().putInt(SERIE, v).apply()

    var meilleureSerie: Int
        get() = prefs.getInt(MEILLEURE_SERIE, 0)
        set(v) = prefs.edit().putInt(MEILLEURE_SERIE, v).apply()

    private companion object {
        const val SERIE = "serie"
        const val MEILLEURE_SERIE = "meilleure_serie"
        const val CLE_API = "api_key"
        const val MODELE = "modele"
        const val LECTURE_AUTO = "lecture_auto"
        const val PIN = "pin"
    }
}
