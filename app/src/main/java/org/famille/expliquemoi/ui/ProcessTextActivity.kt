package org.famille.expliquemoi.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import org.famille.expliquemoi.App

/**
 * Activité invisible ouverte depuis le menu de sélection de texte (« Explique-moi »)
 * ou depuis « Partager ». Elle affiche la feuille d'explication par-dessus JW Library
 * et se ferme quand l'enfant ferme la feuille.
 *
 * Sélectionner un second mot pendant que cette activité est encore vivante ne crée pas
 * toujours une nouvelle instance : quand le navigateur lance l'intention avec
 * FLAG_ACTIVITY_NEW_TASK et qu'une tâche de même affinité existe déjà, Android la
 * réutilise et livre le nouveau texte via [onNewIntent] plutôt que [onCreate]. Sans
 * cette méthode, le second mot n'était jamais lu et l'ancienne feuille restait affichée.
 */
class ProcessTextActivity : AppCompatActivity() {

    private val app get() = application as App

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.journaliser("onCreate this=${System.identityHashCode(this)} taskId=$taskId savedState=${savedInstanceState != null}")
        if (savedInstanceState == null) traiter(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        app.journaliser("onNewIntent this=${System.identityHashCode(this)} taskId=$taskId")
        setIntent(intent)
        traiter(intent)
    }

    override fun onDestroy() {
        app.journaliser("onDestroy this=${System.identityHashCode(this)} isFinishing=$isFinishing")
        super.onDestroy()
    }

    private fun traiter(intent: Intent) {
        val texte = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)

        app.journaliser("traiter texte=«${texte?.take(30)}»")

        if (texte.isNullOrBlank()) {
            finish()
            return
        }

        // onFerme de l'ancienne feuille finirait l'activité (partagée avec la nouvelle) :
        // on le neutralise avant de la fermer.
        (supportFragmentManager.findFragmentByTag(ExplainBottomSheet.TAG) as? ExplainBottomSheet)?.let {
            it.onFerme = null
            it.dismissAllowingStateLoss()
        }

        ExplainBottomSheet.nouvelle(texte).apply {
            onFerme = { finish() }
        }.show(supportFragmentManager, ExplainBottomSheet.TAG)
    }
}
