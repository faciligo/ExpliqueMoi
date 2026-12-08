package org.famille.expliquemoi.ui

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.famille.expliquemoi.App
import org.famille.expliquemoi.R
import org.famille.expliquemoi.data.gemini.GeminiExplainer
import org.famille.expliquemoi.databinding.ActivitySettingsBinding
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Réglages réservés à l'adulte : clé API, modèle, lecture automatique, historique. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private val app get() = application as App

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = app.prefs
        binding.champCle.setText(prefs.apiKey)
        if (prefs.modele == GeminiExplainer.MODELE_FLASH_LITE) binding.radioLite.isChecked = true
        else binding.radioFlash.isChecked = true
        binding.switchLecture.isChecked = prefs.lectureAuto

        binding.btnEnregistrer.setOnClickListener {
            prefs.apiKey = binding.champCle.text?.toString().orEmpty()
            prefs.modele =
                if (binding.radioLite.isChecked) GeminiExplainer.MODELE_FLASH_LITE else GeminiExplainer.MODELE_FLASH
            prefs.lectureAuto = binding.switchLecture.isChecked
            Toast.makeText(this, R.string.reglages_enregistre, Toast.LENGTH_SHORT).show()
        }

        binding.btnPin.setOnClickListener { PinDialog.creer(this, prefs) {} }

        binding.btnVider.setOnClickListener {
            lifecycleScope.launch {
                app.db.motDao().toutSupprimer()
                Toast.makeText(this@SettingsActivity, R.string.reglages_cache_vide, Toast.LENGTH_SHORT).show()
                rafraichir()
            }
        }

        rafraichir()
    }

    private fun rafraichir() {
        lifecycleScope.launch {
            val dao = app.db.motDao()
            val debutMois = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            binding.compteur.text = getString(R.string.reglages_compteur, dao.compterDepuis(debutMois))

            val format = DateFormat.getDateInstance(DateFormat.SHORT)
            binding.historique.removeAllViews()
            dao.recents(100).forEach { m ->
                val mode = when (m.mode) {
                    "A" -> getString(R.string.mode_jworg)
                    "T", "R" -> getString(R.string.mode_temoin)
                    else -> getString(R.string.mode_courant)
                }
                binding.historique.addView(TextView(this@SettingsActivity).apply {
                    text = "${format.format(Date(m.date))}  ·  ${m.mot}  ·  $mode"
                    textSize = 15f
                    setPadding(0, 8, 0, 8)
                })
            }
        }
    }
}
