package org.famille.expliquemoi.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.snackbar.Snackbar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import org.famille.expliquemoi.App
import org.famille.expliquemoi.BuildConfig
import org.famille.expliquemoi.R
import org.famille.expliquemoi.databinding.ActivityMainBinding
import org.famille.expliquemoi.domain.QuizUseCase

/** Accueil : saisie manuelle d'un mot (secours) et derniers mots demandés. */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val app get() = application as App
    private val adapterMots = MotsAdapter { montrer(it.mot) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnExpliquer.setOnClickListener { expliquerSaisie() }
        binding.champMot.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO) { expliquerSaisie(); true } else false
        }
        binding.listeRecents.layoutManager = LinearLayoutManager(this)
        binding.listeRecents.adapter = adapterMots
        ItemTouchHelper(GlisserPourSupprimer(this) { supprimer(it) }).attachToRecyclerView(binding.listeRecents)
        binding.btnTexteDuJour.setOnClickListener { startActivity(Intent(this, TexteDuJourActivity::class.java)) }
        binding.btnReviser.setOnClickListener { startActivity(Intent(this, QuizActivity::class.java)) }
        binding.btnReglages.setOnClickListener {
            PinDialog.demander(this, app.prefs) {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        }

        binding.version.text = getString(R.string.version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)

        if (BuildConfig.DEBUG) {
            montrerDernierPlantage()
            binding.btnJournal.isVisible = true
            binding.btnJournal.setOnClickListener { montrerJournal() }
        }
    }

    /** Trace du plantage précédent, enregistrée par [App] avant la mort du processus. */
    private fun montrerDernierPlantage() {
        val trace = app.dernierPlantage ?: return
        afficherTexteDebug(getString(R.string.plantage_titre), trace) { app.dernierPlantage = null }
    }

    /** Journal des sélections reçues et de la synthèse vocale, pour diagnostiquer sans adb. */
    private fun montrerJournal() {
        val texte = app.journal.ifBlank { "(vide)" }
        afficherTexteDebug("Journal", texte) { app.journal = ""; montrerJournal() }
    }

    private fun afficherTexteDebug(titre: String, texte: String, effacer: () -> Unit) {
        val champ = TextView(this).apply {
            text = texte
            typeface = Typeface.MONOSPACE
            textSize = 10f
            setTextIsSelectable(true)
            val marge = (16 * resources.displayMetrics.density).toInt()
            setPadding(marge, marge, marge, marge)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(titre)
            .setView(ScrollView(this).apply { addView(champ) })
            .setPositiveButton(R.string.plantage_copier) { _, _ ->
                val presse = getSystemService(ClipboardManager::class.java)
                presse.setPrimaryClip(ClipData.newPlainText(titre, texte))
                Toast.makeText(this, R.string.plantage_copie, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.plantage_effacer) { _, _ -> effacer() }
            .show()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            // Les refus enregistrés avant le mode « R » sont reclassés une fois pour toutes.
            app.db.motDao().marquerRefus(getString(R.string.demande_temoin_avec_texte))
            // Seulement les mots qui ont eu une définition : ni erreur, ni « Demande à un Témoin ».
            adapterMots.remplacer(app.db.motDao().recentsDefinis(20))
            majBoutonReviser()
        }
    }

    /** Le quiz a besoin de leurres : sous 3 mots expliqués, il n'a rien à proposer. */
    private suspend fun majBoutonReviser() {
        val appris = app.db.motDao().compterRevisables()
        val assez = appris >= QuizUseCase.MINIMUM
        binding.btnReviser.isEnabled = assez
        binding.reviserBloque.isVisible = !assez
        if (!assez) {
            binding.reviserBloque.text =
                getString(R.string.accueil_reviser_bloque, QuizUseCase.MINIMUM, appris)
        }
    }

    /**
     * Glissement d'un mot : supprimé tout de suite, avec une chance de le reprendre. Il sort aussi
     * de « Réviser mes mots » ; le redemander refait une recherche, rien n'est gardé en cache.
     */
    private fun supprimer(position: Int) {
        val mot = adapterMots.retirer(position)
        lifecycleScope.launch {
            app.db.motDao().supprimer(mot.mot)
            majBoutonReviser()
        }
        Snackbar.make(binding.root, getString(R.string.mot_supprime, mot.mot), Snackbar.LENGTH_LONG)
            .setAction(R.string.mot_annuler) {
                lifecycleScope.launch {
                    app.db.motDao().enregistrer(mot)
                    adapterMots.reinserer(position, mot)
                    majBoutonReviser()
                }
            }
            .show()
    }

    private fun expliquerSaisie() {
        val mot = binding.champMot.text?.toString()?.trim().orEmpty()
        if (mot.isEmpty()) return
        montrer(mot)
    }

    private fun montrer(mot: String) {
        ExplainBottomSheet.nouvelle(mot).apply {
            onFerme = { this@MainActivity.onResume() }
        }.show(supportFragmentManager, ExplainBottomSheet.TAG)
    }
}
