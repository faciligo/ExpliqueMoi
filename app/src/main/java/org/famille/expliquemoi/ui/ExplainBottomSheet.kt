package org.famille.expliquemoi.ui

import android.content.DialogInterface
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.famille.expliquemoi.App
import org.famille.expliquemoi.BuildConfig
import org.famille.expliquemoi.R
import org.famille.expliquemoi.databinding.SheetExplicationBinding
import org.famille.expliquemoi.domain.ExplainUseCase
import org.famille.expliquemoi.domain.Explication

/** La feuille que voit l'enfant : le mot, l'explication, lecture à voix haute, lien jw.org. */
class ExplainBottomSheet : BottomSheetDialogFragment() {

    private var _binding: SheetExplicationBinding? = null
    private val binding get() = _binding!!

    private var lecteur: Lecteur? = null
    private var texteALire: String? = null

    /** Recherche en cours, annulée si l'enfant choisit un autre mot ou réessaie. */
    private var recherche: Job? = null

    var onFerme: (() -> Unit)? = null

    private val app get() = requireActivity().application as App

    /**
     * Mot corrigé à la main. Nécessaire parce que le navigateur envoie parfois la sélection
     * précédente : quand la barre de sélection reste affichée pendant qu'on choisit un autre
     * mot, Chrome garde le texte avec lequel le menu a été construit. Rien côté appli ne peut
     * l'empêcher, d'où cette porte de sortie.
     */
    private var motCorrige: String? = null
    private val selection: String
        get() = motCorrige ?: requireArguments().getString(ARG_SELECTION).orEmpty()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetExplicationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.titreMot.text = selection.trim()
        binding.btnFermer.setOnClickListener { dismiss() }
        binding.btnLire.setOnClickListener { texteALire?.let { lecteur?.lire(it) } }
        // Même réglage que dans les Réglages (adulte) : ce qu'on change ici y est déjà à jour à
        // l'ouverture suivante, et inversement. Le bouton « Lire » reste disponible dans tous les cas.
        binding.switchLectureAuto.isChecked = app.prefs.lectureAuto
        binding.switchLectureAuto.setOnCheckedChangeListener { _, actif ->
            app.prefs.lectureAuto = actif
            // Désactivé pendant la lecture : on se tait tout de suite, et on annule une lecture en attente.
            if (!actif) lecteur?.arreter()
        }
        binding.btnReessayer.setOnClickListener { chercher() }
        binding.titreMot.setOnClickListener { corrigerLeMot() }
        binding.astuceMot.setOnClickListener { corrigerLeMot() }

        lecteur = Lecteur(requireActivity(), app::journaliser)

        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }

        // Plusieurs mots sélectionnés : on demande lequel avant de chercher, au lieu de
        // chercher toute la phrase et de mélanger plusieurs définitions.
        val mots = ExplainUseCase.motsDe(selection)
        if (mots.size > 1) proposerLeChoix(mots) else chercher()
    }

    private fun proposerLeChoix(mots: List<String>) {
        val expression = selection.trim()
        binding.titreMot.text = expression
        binding.astuceMot.isVisible = false
        binding.chargement.isVisible = false
        binding.btnLire.isVisible = false
        binding.texte.text = ""
        binding.choisirTitre.isVisible = true
        binding.choixMots.isVisible = true
        binding.choixMots.removeAllViews()

        // L'expression entière d'abord : le Lexique a ses propres entrées en plusieurs
        // mots (« esprit saint »), qu'un découpage systématique ferait perdre.
        if (ExplainUseCase.expressionProposable(expression)) {
            ajouterChoix(getString(R.string.choix_ensemble), expression)
        }
        mots.forEach { ajouterChoix(it, it) }
    }

    private fun ajouterChoix(etiquette: String, motCherche: String) {
        binding.choixMots.addView(
            Chip(requireContext()).apply {
                text = etiquette
                textSize = 18f
                setOnClickListener { lancer(motCherche) }
            }
        )
    }

    private fun lancer(mot: String) {
        motCorrige = mot
        binding.titreMot.text = mot
        binding.choisirTitre.isVisible = false
        binding.choixMots.isVisible = false
        binding.astuceMot.isVisible = true
        binding.btnLire.isVisible = true
        chercher()
    }

    /** Permet de repartir du bon mot quand le navigateur a envoyé la sélection précédente. */
    private fun corrigerLeMot() {
        val activite = activity ?: return
        val champ = EditText(activite).apply {
            setText(selection.trim())
            inputType = InputType.TYPE_CLASS_TEXT
            setSelectAllOnFocus(true)
            val marge = (24 * resources.displayMetrics.density).toInt()
            setPadding(marge, paddingTop, marge, paddingBottom)
        }
        MaterialAlertDialogBuilder(activite)
            .setTitle(R.string.autre_mot_titre)
            .setView(champ)
            .setPositiveButton(R.string.autre_mot_chercher) { _, _ ->
                val nouveau = champ.text.toString().trim()
                if (nouveau.isEmpty()) return@setPositiveButton
                motCorrige = nouveau
                binding.titreMot.text = nouveau
                chercher()
            }
            .setNegativeButton(R.string.pin_annuler, null)
            .show()
    }

    private fun chercher() {
        app.journaliser("sheet chercher this=${System.identityHashCode(this)} selection=«${selection.take(30)}»")
        montrerChargement()
        recherche?.cancel()
        recherche = viewLifecycleOwner.lifecycleScope.launch {
            app.useCase.expliquer(selection).collect { afficher(it) }
        }
    }

    private fun montrerChargement() {
        binding.chargement.isVisible = true
        messageSysteme(getString(R.string.je_cherche))
        binding.detailDebug.isVisible = false
        binding.sourceLabel.isVisible = false
        binding.btnSource.isVisible = false
        binding.btnReessayer.isVisible = false
        binding.btnLire.isEnabled = false
        texteALire = null
    }

    /**
     * Message de l'appli et non explication : en italique et en gris, pour que l'enfant
     * ne prenne pas « Je cherche… » pour la réponse à son mot.
     */
    private fun messageSysteme(texte: String) {
        binding.texte.text = texte
        binding.texte.setTypeface(null, Typeface.ITALIC)
        binding.texte.setTextColor(ContextCompat.getColor(requireContext(), R.color.texte_systeme))
    }

    private fun explication(texte: String) {
        binding.texte.text = texte
        binding.texte.setTypeface(null, Typeface.NORMAL)
        binding.texte.setTextColor(ContextCompat.getColor(requireContext(), R.color.texte))
    }

    private fun afficher(e: Explication) {
        if (e is Explication.Etape) {
            messageSysteme(
                when (e.quoi) {
                    Explication.Etape.Quoi.RECHERCHE_JWORG ->
                        getString(R.string.etape_recherche, e.precision.orEmpty())
                    Explication.Etape.Quoi.SOURCE_TROUVEE ->
                        if (e.precision.isNullOrBlank()) getString(R.string.etape_source_generique)
                        else getString(R.string.etape_source_trouvee, e.precision)
                    Explication.Etape.Quoi.SIMPLIFICATION -> getString(R.string.etape_simplification)
                    Explication.Etape.Quoi.VERIFICATION -> getString(R.string.etape_verification)
                }
            )
            return
        }

        binding.chargement.isVisible = false
        binding.btnLire.isEnabled = true
        when (e) {
            is Explication.Etape -> Unit // traité plus haut
            is Explication.Enfant -> {
                binding.titreMot.text = e.mot
                explication(e.texte)
                texteALire = e.texte
                if (e.sourceUrl != null) {
                    binding.sourceLabel.isVisible = true
                    binding.btnSource.isVisible = true
                    binding.btnSource.text = getString(R.string.bouton_source)
                    binding.btnSource.setOnClickListener { ouvrir(e.sourceUrl) }
                }
                if (app.prefs.lectureAuto) lecteur?.lire(e.texte)
            }
            is Explication.DemanderAUnTemoin -> {
                binding.titreMot.text = e.mot
                explication(getString(R.string.demande_temoin))
                texteALire = binding.texte.text.toString()
                binding.btnSource.isVisible = true
                binding.btnSource.text = getString(R.string.bouton_chercher_jworg)
                binding.btnSource.setOnClickListener { ouvrir(e.urlRecherche) }
                if (app.prefs.lectureAuto) texteALire?.let { lecteur?.lire(it) }
            }
            is Explication.Erreur -> {
                val message = getString(
                    when (e.genre) {
                        Explication.Erreur.Genre.MOT_VIDE -> R.string.erreur_mot_vide
                        Explication.Erreur.Genre.CLE_MANQUANTE -> R.string.erreur_cle_manquante
                        Explication.Erreur.Genre.CLE_INVALIDE -> R.string.erreur_cle_invalide
                        Explication.Erreur.Genre.TROP_DE_DEMANDES -> R.string.erreur_trop_de_demandes
                        Explication.Erreur.Genre.PAS_INTERNET -> R.string.erreur_pas_internet
                        Explication.Erreur.Genre.AUTRE -> R.string.erreur_generique
                    }
                )
                messageSysteme(message)
                if (BuildConfig.DEBUG && e.detail != null) {
                    binding.detailDebug.isVisible = true
                    binding.detailDebug.text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n${e.detail}"
                }
                texteALire = message
                binding.btnReessayer.isVisible =
                    e.genre != Explication.Erreur.Genre.MOT_VIDE && e.genre != Explication.Erreur.Genre.CLE_MANQUANTE
            }
        }
    }

    private fun ouvrir(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            // Aucun navigateur : on ignore, le texte reste affiché.
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onFerme?.invoke()
    }

    override fun onDestroyView() {
        lecteur?.liberer()
        lecteur = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_SELECTION = "selection"

        const val TAG = "explication"

        fun nouvelle(selection: String) = ExplainBottomSheet().apply {
            arguments = Bundle().apply { putString(ARG_SELECTION, selection) }
        }
    }
}
