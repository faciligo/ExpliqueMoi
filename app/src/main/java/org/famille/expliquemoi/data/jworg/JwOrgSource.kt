package org.famille.expliquemoi.data.jworg

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.time.LocalDate
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.TimeUnit

/** Un extrait de jw.org qui servira de seule base à l'explication. */
data class SourceJwOrg(
    val titre: String,
    val texte: String,
    val url: String,
    /** D'où vient l'extrait : « Lexique de la Bible », « Questions bibliques »… */
    val origine: String,
)

/**
 * Accès en direct à jw.org (aucun texte n'est embarqué dans l'appli).
 *
 * 1. [lexique] : la recherche de la Watchtower Online Library renvoie, en HTML,
 *    la définition du Lexique de la Bible quand le mot y figure.
 * 2. [rechercheJwOrg] : repli sur l'API de recherche publique de jw.org
 *    (Lexique, Questions bibliques, Étude perspicace).
 */
class JwOrgSource(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
    private val wolBase: String = "https://wol.jw.org",
    private val cdnBase: String = "https://b.jw-cdn.org",
) {

    suspend fun lexique(mot: String): SourceJwOrg? = withContext(Dispatchers.IO) {
        val html = get(urlRechercheWol(mot)) ?: return@withContext null
        parseLexique(html, mot, wolBase)
    }

    suspend fun rechercheJwOrg(mot: String): SourceJwOrg? = withContext(Dispatchers.IO) {
        val url = "$cdnBase/apis/search/results/F/all?q=${enc(mot)}&limit=8"
        // Le jeton est gardé en mémoire : avant, il était redemandé à chaque recherche.
        // S'il a expiré, la recherche échoue : on en prend un neuf une seule fois.
        val json = jeton(neuf = false)?.let { get(url, bearer = it) }
            ?: jeton(neuf = true)?.let { get(url, bearer = it) }
            ?: return@withContext null
        parseRecherche(json, mot)
    }

    @Volatile private var jetonEnMemoire: String? = null
    @Volatile private var jetonObtenuLe = 0L

    private fun jeton(neuf: Boolean): String? {
        val actuel = jetonEnMemoire
        val frais = System.currentTimeMillis() - jetonObtenuLe < DUREE_JETON_MS
        if (!neuf && actuel != null && frais) return actuel
        val nouveau = get("$cdnBase/tokens/jworg.jwt")?.trim()?.takeIf { it.isNotEmpty() }
        jetonEnMemoire = nouveau
        jetonObtenuLe = System.currentTimeMillis()
        return nouveau
    }

    /**
     * Le texte du jour. L'adresse sans /fr renvoie du JSON (trois éléments : texte du jour,
     * cahier de réunion, Tour de Garde) ; en cas d'échec, repli sur la page HTML datée.
     */
    suspend fun texteDuJour(date: LocalDate): TexteDuJour? = withContext(Dispatchers.IO) {
        val chemin = "r30/lp-f/${date.year}/${date.monthValue}/${date.dayOfMonth}"
        get("$wolBase/wol/dt/$chemin")?.let { parseTexteDuJour(it, wolBase) }
            ?: get("$wolBase/fr/wol/dt/$chemin")?.let { parseTexteDuJourHtml(it, wolBase) }
    }

    fun urlRechercheWol(mot: String) = "$wolBase/fr/wol/s/r30/lp-f?q=${enc(mot)}"

    /** Lien « Chercher sur jw.org » proposé à l'enfant quand rien n'est trouvé. */
    fun urlRechercheJwOrg(mot: String) = "https://www.jw.org/fr/rechercher/?q=${enc(mot)}"

    @Throws(IOException::class)
    private fun get(url: String, bearer: String? = null): String? {
        val requete = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "fr")
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
            .build()
        client.newCall(requete).execute().use { reponse ->
            if (!reponse.isSuccessful) return null
            return reponse.body?.string()
        }
    }

    companion object {
        private const val DUREE_JETON_MS = 10 * 60 * 1000L

        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        /** Le JSON de /wol/dt/ : on prend l'élément du texte du jour, pas le premier venu. */
        fun parseTexteDuJour(json: String, wolBase: String = "https://wol.jw.org"): TexteDuJour? {
            val items = JSONObject(json).optJSONArray("items") ?: return null
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val contenu = item.optString("content")
                if (!item.optString("caption").startsWith("es") && !contenu.contains("themeScrp")) continue
                val url = item.optString("url").let { if (it.startsWith("/wol/")) "$wolBase/fr$it" else it }
                parseContenuTexteDuJour(contenu, url)?.let { return it }
            }
            return null
        }

        /** La page HTML datée (/fr/wol/dt/) : le texte du jour est dans div.todayItem.pub-es. */
        fun parseTexteDuJourHtml(html: String, wolBase: String = "https://wol.jw.org"): TexteDuJour? {
            val zone = Jsoup.parse(html).selectFirst("div.todayItem.pub-es div.itemData") ?: return null
            return parseContenuTexteDuJour(zone.html(), wolBase)
        }

        /** Le fragment HTML : date, verset (p.themeScrp), commentaire (div.bodyTxt p), source (lien /wol/pc/). */
        fun parseContenuTexteDuJour(brut: String, url: String): TexteDuJour? {
            val doc = Jsoup.parseBodyFragment(brut)
            val verset = doc.selectFirst("p.themeScrp") ?: return null
            val titre = doc.selectFirst("header h2")?.apply { select("span.pageNum").remove() }
                ?.text()?.trim().orEmpty()
            val paragraphes = doc.select("div.bodyTxt p")
            if (paragraphes.isEmpty()) return null
            val lienSource = paragraphes.flatMap { it.select("a[href*=/wol/pc/]") }.lastOrNull()
            return TexteDuJour(
                dateTitre = titre,
                verset = segments(verset, null),
                paragraphes = paragraphes.map { segments(it, lienSource) },
                source = lienSource?.text()?.trim().orEmpty(),
                url = url,
                brut = brut,
            )
        }

        /**
         * Découpe un paragraphe en morceaux touchables (texte) et non touchables (liens :
         * références bibliques). Le lien de la source est retiré, avec le point qui le suit.
         */
        private fun segments(racine: Element, lienSource: Element?): List<Segment> {
            val sortie = ArrayList<Segment>()
            var sauterPoint = false
            fun ajouter(texte: String, touchable: Boolean) {
                if (texte.isEmpty()) return
                val dernier = sortie.lastOrNull()
                if (dernier != null && dernier.touchable == touchable) {
                    sortie[sortie.size - 1] = Segment(dernier.texte + texte, touchable)
                } else {
                    sortie += Segment(texte, touchable)
                }
            }
            fun parcourir(n: Node) {
                when {
                    n is TextNode -> {
                        var t = n.wholeText
                        if (sauterPoint) {
                            sauterPoint = false
                            t = t.removePrefix(".")
                        }
                        ajouter(t, true)
                    }
                    n is Element && n.tagName() == "a" -> {
                        if (n === lienSource) sauterPoint = true else ajouter(n.text(), false)
                    }
                    n is Element -> n.childNodes().forEach { parcourir(it) }
                }
            }
            racine.childNodes().forEach { parcourir(it) }
            if (lienSource != null && sortie.isNotEmpty()) {
                val d = sortie.last()
                sortie[sortie.size - 1] = Segment(d.texte.trimEnd(), d.touchable)
            }
            return sortie
        }

        /** Extrait la définition du Lexique de la Bible d'une page de résultats WOL. */
        fun parseLexique(html: String, mot: String, wolBase: String = "https://wol.jw.org"): SourceJwOrg? {
            val doc = Jsoup.parse(html)
            val li = doc.selectFirst("li.definition.pub-nwtstg") ?: return null
            val texte = li.select("div.bodyTxt p").joinToString(" ") { it.text() }.trim()
            if (texte.isEmpty()) return null

            val docId = li.classNames().firstOrNull { it.startsWith("docId-") }?.removePrefix("docId-")
            val url = if (docId != null) "$wolBase/fr/wol/d/r30/lp-f/$docId"
            else "$wolBase/fr/wol/s/r30/lp-f?q=${enc(mot)}"

            val titre = doc.selectFirst("ul.resultContentTopic li.caption")?.text()
                ?.trim()?.takeIf { it.isNotEmpty() } ?: mot

            return SourceJwOrg(titre = titre, texte = texte, url = url, origine = "Lexique de la Bible")
        }

        /** Priorité des rubriques jw.org : plus le chiffre est bas, plus c'est adapté à un enfant. */
        private fun priorite(context: String): Int? {
            val c = context.lowercase()
            return when {
                c.contains("lexique") -> 0
                c.contains("questions bibliques") -> 1
                c.contains("perspicace") -> 2
                else -> null
            }
        }

        /** Minuscules sans accents, pour comparer un titre jw.org au mot cherché. */
        private fun sansAccents(s: String): String =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "")
                .trim()

        /**
         * N'accepte un résultat que si son titre est bien le mot cherché : sans cela, un
         * article quelconque contenant le mot dans son texte servirait de définition.
         * Tolère le pluriel dans un sens comme dans l'autre (« évangélisateurs » ↔ « Évangélisateur »).
         */
        fun titreCorrespond(titre: String, mot: String): Boolean {
            val t = sansAccents(titre)
            val m = sansAccents(mot)
            if (t.isEmpty() || m.length < 4) return false
            return t == m || t.startsWith(m) || m.startsWith(t)
        }

        /** Choisit le meilleur résultat de l'API de recherche jw.org (JSON). */
        fun parseRecherche(json: String, mot: String): SourceJwOrg? {
            val racine = JSONObject(json)
            val groupes = racine.optJSONArray("results") ?: return null
            var meilleur: Pair<Int, SourceJwOrg>? = null

            for (g in 0 until groupes.length()) {
                val groupe = groupes.optJSONObject(g) ?: continue
                val items = groupe.optJSONArray("results") ?: continue
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    if (item.optString("type") != "item") continue
                    val context = item.optString("context")
                    val prio = priorite(context) ?: continue
                    if (!titreCorrespond(item.optString("title"), mot)) continue
                    val snippet = Jsoup.parse(item.optString("snippet")).text().trim()
                    if (snippet.isEmpty()) continue
                    val url = item.optJSONObject("links")?.optString("jw.org").orEmpty()
                        .ifEmpty { "https://www.jw.org/fr/" }
                    val source = SourceJwOrg(
                        titre = item.optString("title").ifEmpty { context },
                        texte = snippet,
                        url = url,
                        origine = context,
                    )
                    if (meilleur == null || prio < meilleur.first) meilleur = prio to source
                }
            }
            return meilleur?.second
        }
    }
}
