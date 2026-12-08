package org.famille.expliquemoi.ui

import android.app.Activity
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.famille.expliquemoi.R
import org.famille.expliquemoi.data.prefs.SecurePrefs

/** Code PIN à 4 chiffres qui protège les réglages (réservé à l'adulte responsable). */
object PinDialog {

    fun demander(activity: Activity, prefs: SecurePrefs, onOk: () -> Unit) {
        val pinExistant = prefs.pin
        if (pinExistant == null) creer(activity, prefs, onOk) else verifier(activity, pinExistant, onOk)
    }

    fun creer(activity: Activity, prefs: SecurePrefs, onOk: () -> Unit) {
        val champ = champPin(activity)
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.pin_creer_titre)
            .setMessage(R.string.pin_creer_message)
            .setView(champ)
            .setPositiveButton(R.string.pin_ok) { _, _ ->
                val pin = champ.text.toString()
                if (pin.length == 4 && pin.all { it.isDigit() }) {
                    prefs.pin = pin
                    onOk()
                } else {
                    Toast.makeText(activity, R.string.pin_invalide, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.pin_annuler, null)
            .show()
    }

    private fun verifier(activity: Activity, attendu: String, onOk: () -> Unit) {
        val champ = champPin(activity)
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.pin_saisir_titre)
            .setMessage(R.string.pin_saisir_message)
            .setView(champ)
            .setPositiveButton(R.string.pin_ok) { _, _ ->
                if (champ.text.toString() == attendu) onOk()
                else Toast.makeText(activity, R.string.pin_faux, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.pin_annuler, null)
            .show()
    }

    private fun champPin(activity: Activity) = EditText(activity).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val marge = (24 * resources.displayMetrics.density).toInt()
        setPadding(marge, paddingTop, marge, paddingBottom)
    }
}
