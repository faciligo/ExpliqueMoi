package org.famille.expliquemoi.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * Prépare à l'avance l'explication des mots difficiles du texte du jour, pour que le toucher d'un
 * mot souligné réponde tout de suite. Tourne dans la portée de l'appli : continue si l'enfant
 * quitte l'écran. Deux mots à la fois au plus, pour rester dans les limites du palier gratuit.
 * Les mots préparés sont enregistrés « non vus » : ils n'entrent ni dans « Mes derniers mots »
 * ni dans le quiz tant que l'enfant ne les a pas ouverts.
 */
class PreparationTexteDuJour(
    private val useCase: ExplainUseCase,
    private val portee: CoroutineScope,
) {
    /** [actifs] : mots en cours ou en attente de préparation (0 = plus rien ne tourne). */
    data class Etat(val prets: Set<String> = emptySet(), val total: Int = 0, val actifs: Int = 0)

    private val _etat = MutableStateFlow(Etat())
    val etat: StateFlow<Etat> = _etat.asStateFlow()

    private var motsActuels: List<String> = emptyList()
    private val enCours = ConcurrentHashMap.newKeySet<String>()
    private val limite = Semaphore(2)

    /** À appeler depuis le fil principal. Relancer avec la même liste ne refait que les mots manquants. */
    fun lancer(mots: List<String>) {
        val cles = mots.map { ExplainUseCase.normaliser(it) }.filter { it.isNotEmpty() }.distinct()
        if (cles != motsActuels) {
            motsActuels = cles
            _etat.value = Etat(total = cles.size)
        }
        for (mot in cles) {
            if (mot in _etat.value.prets || !enCours.add(mot)) continue
            _etat.update { it.copy(actifs = enCours.size) }
            portee.launch {
                try {
                    limite.withPermit { preparer(mot) }
                } finally {
                    enCours.remove(mot)
                    _etat.update { it.copy(actifs = enCours.size) }
                }
            }
        }
    }

    private suspend fun preparer(mot: String) {
        var erreur = false
        useCase.expliquer(mot, prepare = true).collect { if (it is Explication.Erreur) erreur = true }
        if (!erreur && mot in motsActuels) _etat.update { it.copy(prets = it.prets + mot) }
    }
}
