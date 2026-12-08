package org.famille.expliquemoi.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch
import org.famille.expliquemoi.App
import org.famille.expliquemoi.R
import org.famille.expliquemoi.databinding.ActivityQuizBinding
import org.famille.expliquemoi.domain.Preparation
import org.famille.expliquemoi.domain.Question

/** Réviser mes mots : le mot est donné, il faut retrouver son explication parmi trois. */
class QuizActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQuizBinding
    private val app get() = application as App

    private var questions: List<Question> = emptyList()
    private var index = 0
    private var score = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQuizBinding.inflate(layoutInflater)
        setContentView(binding.root)
        afficherSerie()

        lifecycleScope.launch {
            when (val p = app.quiz.preparer()) {
                Preparation.PasAssezDeMots -> terminerAvecMessage(getString(R.string.quiz_pas_assez))
                is Preparation.Prete -> {
                    questions = p.questions
                    poser()
                    // Aucun mot à revoir pour l'instant : on révise quand même, mais il faut le dire sans
                    // contredire le quiz qui s'affiche juste au-dessus.
                    if (p.revisionAnticipee) {
                        binding.message.isVisible = true
                        binding.message.text = getString(R.string.quiz_deja_a_jour)
                    }
                }
            }
        }
    }

    private fun poser() {
        val q = questions[index]
        binding.progression.text = "${index + 1} / ${questions.size}"
        binding.question.text = getString(R.string.quiz_question, q.mot.mot)
        binding.retour.text = ""
        binding.btnSuivant.isVisible = false
        binding.choix.removeAllViews()

        q.choix.forEachIndexed { i, texte ->
            binding.choix.addView(boutonChoix(texte) { repondre(q, i) })
        }
    }

    private fun boutonChoix(texte: String, auClic: () -> Unit) =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = texte
            textSize = 16f
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            // Les boutons Material sont des pilules : un texte sur 4 ou 5 lignes dépassait des bouts
            // arrondis. Coins modérés et marge intérieure, pour que le texte reste dans le cadre.
            val dp = resources.displayMetrics.density
            cornerRadius = (16 * dp).toInt()
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = (8 * resources.displayMetrics.density).toInt() }
            setOnClickListener { auClic() }
        }

    private fun repondre(q: Question, choisi: Int) {
        // La note d'introduction a fait son office dès la première réponse.
        binding.message.isVisible = false
        lifecycleScope.launch {
            val correct = app.quiz.repondre(q, choisi)
            val prefs = app.prefs
            if (correct) {
                score++
                prefs.serie = prefs.serie + 1
                if (prefs.serie > prefs.meilleureSerie) prefs.meilleureSerie = prefs.serie
            } else {
                prefs.serie = 0
            }
            afficherSerie()

            val vert = ColorStateList.valueOf(ContextCompat.getColor(this@QuizActivity, R.color.juste))
            val rouge = ColorStateList.valueOf(ContextCompat.getColor(this@QuizActivity, R.color.faux))
            for (i in 0 until binding.choix.childCount) {
                val bouton = binding.choix.getChildAt(i) as MaterialButton
                bouton.isEnabled = false
                when {
                    i == q.bonneReponse -> { bouton.strokeColor = vert; bouton.setTextColor(vert); bouton.strokeWidth = 6 }
                    i == choisi -> { bouton.strokeColor = rouge; bouton.setTextColor(rouge) }
                }
            }
            binding.retour.text = getString(if (correct) R.string.quiz_bravo else R.string.quiz_rate)

            binding.btnSuivant.isVisible = true
            val dernier = index == questions.lastIndex
            binding.btnSuivant.text = getString(if (dernier) R.string.quiz_terminer else R.string.quiz_suivant)
            binding.btnSuivant.setOnClickListener {
                if (dernier) montrerFin() else { index++; poser() }
            }
        }
    }

    private fun afficherSerie() {
        binding.serie.text = getString(R.string.quiz_serie, app.prefs.serie)
    }

    /** Écran de fin : récompense selon la proportion de bonnes réponses, plus la série et le record. */
    private fun montrerFin() {
        viderQuiz()
        val total = questions.size
        val part = if (total == 0) 0.0 else score.toDouble() / total
        val (trophee, titre) = when {
            part >= 1.0 -> "🏆" to R.string.fin_parfait
            part >= 0.8 -> "🥇" to R.string.fin_tres_bien
            part >= 0.5 -> "🥈" to R.string.fin_bien
            else -> "💪" to R.string.fin_encore
        }

        binding.fin.isVisible = true
        binding.finTrophee.text = trophee
        binding.finTitre.text = getString(titre)
        binding.finScore.text = getString(R.string.fin_score, score, total)

        val prefs = app.prefs
        binding.finSerie.isVisible = prefs.serie > 0
        binding.finSerie.text = getString(R.string.fin_serie, prefs.serie)
        // Le record ne s'affiche que s'il dépasse la série en cours, sinon il la répète.
        binding.finRecord.isVisible = prefs.meilleureSerie > 0
        binding.finRecord.text = getString(
            if (prefs.serie >= prefs.meilleureSerie && prefs.serie > 0) R.string.fin_record_battu
            else R.string.fin_record,
            prefs.meilleureSerie,
        )

        binding.btnSuivant.isVisible = true
        binding.btnSuivant.text = getString(R.string.quiz_terminer)
        binding.btnSuivant.setOnClickListener { finish() }
    }

    private fun terminerAvecMessage(texte: String) {
        viderQuiz()
        binding.message.isVisible = true
        binding.message.text = texte
        binding.btnSuivant.isVisible = true
        binding.btnSuivant.text = getString(R.string.quiz_terminer)
        binding.btnSuivant.setOnClickListener { finish() }
    }

    private fun viderQuiz() {
        binding.question.text = ""
        binding.progression.text = ""
        binding.choix.removeAllViews()
        binding.retour.text = ""
        binding.message.isVisible = false
    }
}
