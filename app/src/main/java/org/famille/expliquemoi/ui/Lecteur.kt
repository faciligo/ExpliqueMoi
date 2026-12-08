package org.famille.expliquemoi.ui

import android.app.Activity
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.famille.expliquemoi.R
import java.io.File
import java.util.Locale

/**
 * Lecture à voix haute, partagée par la feuille d'explication et l'écran « Texte du jour ».
 *
 * On laisse le moteur choisi dans les réglages Android. Forcer celui de Google a été
 * essayé puis abandonné : sur ce téléphone il échoue même en écrivant dans un fichier,
 * et l'imposer empêcherait d'utiliser un autre moteur que l'adulte installerait.
 *
 * [surChangement] est appelé sur le fil principal : vrai quand la lecture commence, faux quand elle s'arrête.
 * À libérer avec [liberer].
 */
class Lecteur(
    private val activite: Activity,
    private val journaliser: (String) -> Unit,
    private val surChangement: (Boolean) -> Unit = {},
) {
    private var tts: TextToSpeech? = null
    private var pret = false
    private var texteEnAttente: String? = null
    private var dernierTexte: String? = null
    private var lecteur: MediaPlayer? = null
    private val fichier = File(activite.cacheDir, "lecture-${System.identityHashCode(this)}.wav")
    private val principal = Handler(Looper.getMainLooper())

    init {
        tts = TextToSpeech(activite) { statut -> surInit(statut) }
    }

    /** Lit [texte] ; si le moteur n'est pas encore prêt, la lecture démarre dès qu'il l'est. */
    fun lire(texte: String) {
        dernierTexte = texte
        if (!pret) {
            journaliser("tts lire() avant que le moteur soit prêt : mis en attente")
            texteEnAttente = texte
            return
        }
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f)
        }
        val resultat = tts?.speak(texte, TextToSpeech.QUEUE_FLUSH, params, "lecture-${System.nanoTime()}")
        journaliser("tts speak(«${texte.take(20)}»)=$resultat")
    }

    /** Coupe la lecture en cours et annule une lecture en attente. */
    fun arreter() {
        texteEnAttente = null
        tts?.stop()
        runCatching { lecteur?.stop() } // état invalide si rien ne jouait : sans conséquence
        changement(false)
    }

    fun liberer() {
        lecteur?.release()
        lecteur = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        fichier.delete()
    }

    private fun changement(enCours: Boolean) {
        principal.post { surChangement(enCours) }
    }

    private fun surInit(statut: Int) {
        pret = statut == TextToSpeech.SUCCESS
        val moteurs = tts?.engines?.joinToString(", ") { it.name }
        journaliser("tts init statut=$statut pret=$pret moteur=${tts?.defaultEngine} installes=[$moteurs]")
        if (!pret) return

        preparerVoixFrancaise()

        // Sur certaines ROM, l'absence d'attributs explicites fait échouer la sortie audio.
        tts?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )

        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                journaliser("tts onStart $id")
                if (id?.startsWith(PREFIXE_FICHIER) != true) changement(true)
            }

            override fun onDone(id: String?) {
                journaliser("tts onDone $id")
                if (id?.startsWith(PREFIXE_FICHIER) == true) jouerFichier() else changement(false)
            }

            @Deprecated("requis par l'interface")
            override fun onError(id: String?) = journaliser("tts onError $id")

            override fun onError(id: String?, code: Int) {
                journaliser("tts onError $id code=$code")
                // ERROR_OUTPUT vient de l'étage audio du moteur, pas de la synthèse :
                // on retente en passant par un fichier qu'on joue soi-même.
                if (id?.startsWith(PREFIXE_FICHIER) == true) signalerEchec()
                else synthetiserDansFichier()
            }
        })
        texteEnAttente?.let {
            texteEnAttente = null
            lire(it)
        }
    }

    /**
     * `Locale.FRENCH` ne porte que la langue (« fr ») ; plusieurs moteurs n'en font rien de
     * bon et échouent ensuite à la synthèse. On demande donc « fr_FR », puis on choisit
     * explicitement une voix réellement installée et qui n'exige pas le réseau : une voix
     * marquée « notInstalled » laisse `setLanguage` réussir mais fait échouer `speak()`.
     */
    private fun preparerVoixFrancaise() {
        val langue = tts?.setLanguage(Locale.FRANCE)
        journaliser("tts setLanguage(fr_FR)=$langue")

        val francaises = tts?.voices?.filter { it.locale.language == Locale.FRENCH.language }.orEmpty()
        val utilisables = francaises.filter {
            !it.isNetworkConnectionRequired && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }
        journaliser("tts voix fr=${francaises.size} utilisables=${utilisables.size}")

        val choisie = utilisables.minByOrNull { it.quality }
        if (choisie != null) {
            val pose = tts?.setVoice(choisie)
            journaliser("tts setVoice(${choisie.name})=$pose")
            return
        }

        // Aucune voix française exploitable : l'appli ne peut rien y faire seule, il faut
        // laisser le système télécharger les données vocales.
        journaliser("tts aucune voix fr installée → proposition d'installation")
        proposerInstallationVoix()
    }

    private fun proposerInstallationVoix() {
        principal.post {
            if (activite.isFinishing || activite.isDestroyed) return@post
            MaterialAlertDialogBuilder(activite)
                .setTitle(R.string.voix_titre)
                .setMessage(R.string.voix_message)
                .setPositiveButton(R.string.voix_installer) { _, _ ->
                    try {
                        activite.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                    } catch (_: Exception) {
                        Toast.makeText(activite, R.string.voix_indisponible, Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton(R.string.pin_annuler, null)
                .show()
        }
    }

    /**
     * Repli quand `speak()` échoue à la sortie audio : on fait écrire la parole dans un
     * fichier, puis on le joue avec [MediaPlayer], donc sans utiliser l'étage audio du moteur.
     */
    private fun synthetiserDansFichier() {
        val t = dernierTexte ?: return
        val resultat = tts?.synthesizeToFile(t, Bundle(), fichier, "$PREFIXE_FICHIER${System.nanoTime()}")
        journaliser("tts synthesizeToFile=$resultat")
        if (resultat != TextToSpeech.SUCCESS) signalerEchec()
    }

    private fun jouerFichier() {
        activite.runOnUiThread {
            try {
                lecteur?.release()
                lecteur = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(fichier.absolutePath)
                    setOnErrorListener { _, quoi, extra ->
                        journaliser("lecteur erreur quoi=$quoi extra=$extra")
                        signalerEchec()
                        true
                    }
                    setOnCompletionListener { changement(false) }
                    prepare()
                    start()
                }
                changement(true)
                journaliser("lecteur démarré (${fichier.length()} octets)")
            } catch (e: Exception) {
                journaliser("lecteur exception ${e.javaClass.simpleName}: ${e.message}")
                signalerEchec()
            }
        }
    }

    private fun signalerEchec() {
        changement(false)
        activite.runOnUiThread {
            if (!activite.isFinishing) Toast.makeText(activite, R.string.erreur_lecture, Toast.LENGTH_SHORT).show()
        }
    }

    private companion object {
        const val PREFIXE_FICHIER = "fichier-"
    }
}
