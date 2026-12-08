package org.famille.expliquemoi

import android.app.Application
import android.content.Context
import androidx.room.Room
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.famille.expliquemoi.data.cache.AppDatabase
import org.famille.expliquemoi.data.gemini.GeminiExplainer
import org.famille.expliquemoi.data.jworg.JwOrgSource
import org.famille.expliquemoi.data.prefs.SecurePrefs
import org.famille.expliquemoi.domain.ExplainUseCase
import org.famille.expliquemoi.domain.Gabarits
import org.famille.expliquemoi.domain.PreparationTexteDuJour
import org.famille.expliquemoi.data.jworg.TexteDuJourStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Point d'assemblage des composants (pas de framework d'injection pour rester simple). */
class App : Application() {

    val prefs: SecurePrefs by lazy { SecurePrefs(this) }

    /**
     * Le processus meurt avant qu'on puisse montrer quoi que ce soit : la trace est donc
     * écrite ici, puis relue au lancement suivant. Prefs en clair et [android.content.SharedPreferences.Editor.commit]
     * synchrone, parce qu'un stockage chiffré peut lui-même échouer pendant un plantage.
     */
    private val plantages by lazy { getSharedPreferences("plantages", Context.MODE_PRIVATE) }

    var dernierPlantage: String?
        get() = plantages.getString(DERNIER, null)
        set(v) {
            plantages.edit().apply { if (v == null) remove(DERNIER) else putString(DERNIER, v) }.commit()
        }

    /**
     * Journal des évènements utiles quand on ne peut pas brancher adb : sélections reçues
     * par [org.famille.expliquemoi.ui.ProcessTextActivity], état de la synthèse vocale.
     * Toujours actif (pas seulement en debug) puisque c'est le seul moyen de diagnostiquer
     * sur ce poste.
     */
    fun journaliser(ligne: String) {
        val quand = SimpleDateFormat("HH:mm:ss.SSS", Locale.FRANCE).format(Date())
        val lignes = journal.split("\n").filter { it.isNotBlank() } + "$quand · $ligne"
        plantages.edit().putString(JOURNAL, lignes.takeLast(60).joinToString("\n")).apply()
    }

    var journal: String
        get() = plantages.getString(JOURNAL, "").orEmpty()
        set(v) = plantages.edit().putString(JOURNAL, v).apply()

    override fun onCreate() {
        super.onCreate()
        val precedent = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { fil, e ->
            try {
                dernierPlantage = trace(fil, e)
            } catch (_: Throwable) {
                // Si même l'enregistrement échoue, on laisse le système faire son travail.
            }
            precedent?.uncaughtException(fil, e)
        }
    }

    private fun trace(fil: Thread, e: Throwable): String {
        val quand = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(Date())
        val pile = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
        return "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · $quand · fil « ${fil.name} »\n\n$pile"
    }

    val db: AppDatabase by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, "expliquemoi.db")
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()
    }

    val jwOrg: JwOrgSource by lazy { JwOrgSource() }

    /** Pour le travail qui doit survivre à l'écran qui l'a lancé (préparation du texte du jour). */
    val portee = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val texteDuJourStore: TexteDuJourStore by lazy {
        TexteDuJourStore(getSharedPreferences("texte_du_jour", Context.MODE_PRIVATE))
    }

    val preparation: PreparationTexteDuJour by lazy { PreparationTexteDuJour(useCase, portee) }

    val quiz: org.famille.expliquemoi.domain.QuizUseCase by lazy {
        org.famille.expliquemoi.domain.QuizUseCase(db.motDao())
    }

    val useCase: ExplainUseCase by lazy {
        ExplainUseCase(
            jw = jwOrg,
            moteurFactory = ::creerMoteur,
            dao = db.motDao(),
            gabarits = Gabarits(messageTemoinAvecTexte = getString(R.string.demande_temoin_avec_texte)),
        )
    }

    fun creerMoteur(): GeminiExplainer? {
        if (!prefs.aUneCle) return null
        return GeminiExplainer(
            apiKey = prefs.apiKey,
            modele = prefs.modele,
            promptSysteme = getString(R.string.prompt_systeme),
            gabaritModeA = { mot, url, texte -> getString(R.string.prompt_mode_a, mot, url, texte) },
            gabaritModeB = { mot -> getString(R.string.prompt_mode_b, mot) },
            promptSystemeChoix = getString(R.string.prompt_systeme_choix),
            gabaritChoix = { texte -> getString(R.string.prompt_mots_difficiles, texte) },
        )
    }

    private companion object {
        const val DERNIER = "dernier"
        const val JOURNAL = "journal"
    }
}
