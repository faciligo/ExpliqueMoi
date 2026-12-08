package org.famille.expliquemoi.ui

import android.graphics.Color
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.famille.expliquemoi.App
import org.famille.expliquemoi.R
import org.famille.expliquemoi.data.jworg.JwOrgSource
import org.famille.expliquemoi.data.jworg.Segment
import org.famille.expliquemoi.data.jworg.TexteDuJour
import org.famille.expliquemoi.databinding.ActivityTexteDuJourBinding
import org.famille.expliquemoi.domain.ExplainUseCase
import org.famille.expliquemoi.domain.MotsDuTexte
import org.famille.expliquemoi.domain.PreparationTexteDuJour
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

/**
 * Le texte du jour de jw.org, dans l'appli. Chaque mot se touche pour avoir son explication.
 * Les mots difficiles (choisis par le modèle) sont en couleur, et leur explication est préparée
 * à l'avance : elle s'affiche tout de suite.
 */
class TexteDuJourActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTexteDuJourBinding
    private lateinit var lecteur: Lecteur
    private val app get() = application as App

    private var texte: TexteDuJour? = null
    private var jourAffiche: String? = null
    /** Clés (minuscules, sans élision) des mots difficiles du jour. */
    private var difficiles: Set<String> = emptySet()
    private var etatPreparation = PreparationTexteDuJour.Etat()
    private var enLecture = false
    private var chargement: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTexteDuJourBinding.inflate(layoutInflater)
        setContentView(binding.root)

        lecteur = Lecteur(this, app::journaliser) { actif ->
            enLecture = actif
            majBoutonEcouter()
        }

        binding.btnRetour.setOnClickListener { finish() }
        binding.btnReessayer.setOnClickListener { charger(force = true) }
        binding.btnEcouter.setOnClickListener {
            val t = texte ?: return@setOnClickListener
            if (enLecture) lecteur.arreter() else lecteur.lire(t.pourLecture())
        }
        for (v in listOf(binding.verset, binding.corps)) {
            v.movementMethod = LinkMovementMethod.getInstance()
            v.highlightColor = Color.TRANSPARENT
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.preparation.etat.collect { etat ->
                    etatPreparation = etat
                    texte?.let { afficherTexte(it) }
                    majEtat()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Le jour a pu changer pendant que l'écran était en veille.
        charger(force = false)
    }

    override fun onStop() {
        lecteur.arreter()
        super.onStop()
    }

    override fun onDestroy() {
        lecteur.liberer()
        super.onDestroy()
    }

    private fun charger(force: Boolean) {
        val jour = LocalDate.now()
        val cle = jour.toString()
        if (!force && cle == jourAffiche && texte != null) return

        chargement?.cancel()
        chargement = lifecycleScope.launch {
            val enCache = app.texteDuJourStore.lire(cle)
                ?.let { (brut, url) -> JwOrgSource.parseContenuTexteDuJour(brut, url) }
            val t = enCache ?: run {
                montrerChargement()
                val frais = try {
                    app.jwOrg.texteDuJour(jour)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    app.journaliser("texte du jour : ${e.javaClass.simpleName}: ${e.message}")
                    null
                }
                frais?.also { app.texteDuJourStore.ecrire(cle, it.brut, it.url) }
            }
            if (t == null) {
                montrerErreur()
                return@launch
            }

            texte = t
            jourAffiche = cle
            difficiles = emptySet()
            binding.titreDate.text = t.dateTitre
            binding.source.text = if (t.source.isBlank()) "" else getString(R.string.texte_du_jour_source, t.source)
            binding.btnEcouter.isVisible = true
            binding.btnReessayer.isVisible = false
            afficherTexte(t)
            majEtat()

            val mots = motsDifficiles(t, cle)
            difficiles = mots.map { MotsDuTexte.cle(it) }.toSet()
            afficherTexte(t)
            if (mots.isNotEmpty()) app.preparation.lancer(mots)
            majEtat()
        }
    }

    /** Ceux du jour s'ils sont déjà connus ; sinon on les demande au modèle (sans clé : aucun mot en couleur). */
    private suspend fun motsDifficiles(t: TexteDuJour, cle: String): List<String> {
        app.texteDuJourStore.motsDifficiles(cle)?.let { return it }
        val moteur = app.creerMoteur() ?: return emptyList()
        return try {
            moteur.motsDifficiles(t.pourAnalyse()).also {
                // Une liste vide est le signe d'un échec : on ne la garde pas, pour réessayer à la prochaine ouverture.
                if (it.isNotEmpty()) app.texteDuJourStore.ecrireMots(cle, it)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            app.journaliser("mots difficiles : ${e.javaClass.simpleName}: ${e.message}")
            emptyList()
        }
    }

    private fun montrerChargement() {
        binding.etat.text = getString(R.string.texte_du_jour_chargement)
        binding.btnReessayer.isVisible = false
        binding.btnEcouter.isVisible = false
    }

    private fun montrerErreur() {
        binding.etat.text = getString(R.string.texte_du_jour_erreur)
        binding.btnReessayer.isVisible = true
        binding.btnEcouter.isVisible = false
    }

    private fun majBoutonEcouter() {
        binding.btnEcouter.setText(if (enLecture) R.string.texte_du_jour_arreter else R.string.texte_du_jour_ecouter)
    }

    /** Progression de la préparation tant qu'elle tourne ; ensuite, le conseil d'utilisation. */
    private fun majEtat() {
        if (texte == null) return
        val total = difficiles.size
        val faits = difficiles.count { ExplainUseCase.normaliser(it) in etatPreparation.prets }
        binding.etat.text =
            if (total > 0 && etatPreparation.actifs > 0 && faits < total) {
                getString(R.string.texte_du_jour_prepare, faits, total)
            } else {
                getString(R.string.texte_du_jour_astuce)
            }
    }

    private fun afficherTexte(t: TexteDuJour) {
        binding.verset.text = construire(listOf(t.verset))
        binding.corps.text = construire(t.paragraphes)
    }

    /** Un `ClickableSpan` par mot ; les mots difficiles ont un fond, et un soulignement une fois leur explication prête. */
    private fun construire(paragraphes: List<List<Segment>>): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        paragraphes.forEachIndexed { i, segments ->
            if (i > 0) sb.append("\n\n")
            for (seg in segments) {
                if (!seg.touchable) {
                    sb.append(seg.texte)
                    continue
                }
                var dernier = 0
                for (m in MotsDuTexte.MOT.findAll(seg.texte)) {
                    sb.append(seg.texte, dernier, m.range.first)
                    val debut = sb.length
                    sb.append(m.value)
                    marquer(sb, debut, sb.length, m.value)
                    dernier = m.range.last + 1
                }
                sb.append(seg.texte, dernier, seg.texte.length)
            }
        }
        return sb
    }

    private fun marquer(sb: SpannableStringBuilder, debut: Int, fin: Int, mot: String) {
        sb.setSpan(
            object : ClickableSpan() {
                override fun onClick(widget: View) = ouvrirMot(mot)

                // Pas de bleu souligné par défaut : les mots ordinaires ressemblent à du texte.
                override fun updateDrawState(ds: TextPaint) = Unit
            },
            debut, fin, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        val cle = MotsDuTexte.cle(mot)
        if (cle in difficiles) {
            sb.setSpan(
                BackgroundColorSpan(ContextCompat.getColor(this, R.color.mot_difficile)),
                debut, fin, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            if (ExplainUseCase.normaliser(cle) in etatPreparation.prets) {
                sb.setSpan(UnderlineSpan(), debut, fin, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    private fun ouvrirMot(mot: String) {
        lecteur.arreter()
        // Une explication déjà ouverte est remplacée ; son rappel de fermeture ne doit rien faire.
        (supportFragmentManager.findFragmentByTag(ExplainBottomSheet.TAG) as? ExplainBottomSheet)?.let {
            it.onFerme = null
            it.dismissAllowingStateLoss()
        }
        ExplainBottomSheet.nouvelle(MotsDuTexte.sansElision(mot))
            .show(supportFragmentManager, ExplainBottomSheet.TAG)
    }
}
