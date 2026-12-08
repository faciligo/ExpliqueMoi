package org.famille.expliquemoi.data.jworg

/** Un morceau du texte : [touchable] = faux pour les références bibliques et la source. */
data class Segment(val texte: String, val touchable: Boolean)

/**
 * Le texte du jour de la Watchtower Online Library. [brut] est le fragment HTML d'origine,
 * gardé pour pouvoir le relire hors ligne.
 */
data class TexteDuJour(
    val dateTitre: String,
    val verset: List<Segment>,
    val paragraphes: List<List<Segment>>,
    val source: String,
    val url: String,
    val brut: String,
) {
    /** Le verset et le commentaire, sans la date ni la source : ce que l'on fait analyser. */
    fun pourAnalyse(): String =
        (listOf(verset.joinToString("") { it.texte }) +
            paragraphes.map { p -> p.joinToString("") { it.texte } })
            .joinToString("\n")

    /** Tout le texte à lire à voix haute, sans la source. */
    fun pourLecture(): String = dateTitre + "\n" + pourAnalyse()
}
