package org.famille.expliquemoi.data.gemini

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.famille.expliquemoi.data.jworg.SourceJwOrg
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Ce que le moteur renvoie à l'appli. */
sealed class ReponseIa {
    data class Texte(val texte: String) : ReponseIa()
    data class Classification(val theocratique: Boolean, val explication: String) : ReponseIa()
    /** Le modèle a refusé de répondre, ou sa réponse a été bloquée. */
    object Refus : ReponseIa()
}

/** [detail] porte le code HTTP et le message de l'API, indispensables pour diagnostiquer. */
class ErreurIa(
    val genre: Genre,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception("${genre.name}${detail?.let { " · $it" }.orEmpty()}", cause) {
    enum class Genre { CLE_INVALIDE, TROP_DE_DEMANDES, PAS_INTERNET, AUTRE }
}

/**
 * Appels à l'API Gemini (`generateContent`) en HTTP direct.
 *
 * - Mode A ([reformuler]) : un texte jw.org est fourni, le modèle ne fait que le reformuler.
 * - Mode B ([classer]) : aucun texte jw.org ; le modèle dit si le mot est théocratique
 *   (auquel cas il ne l'explique pas) ou courant (auquel cas il l'explique).
 */
class GeminiExplainer(
    private val apiKey: String,
    private val modele: String,
    private val promptSysteme: String,
    private val gabaritModeA: (mot: String, url: String, texte: String) -> String,
    private val gabaritModeB: (mot: String) -> String,
    private val urlBase: String = "https://generativelanguage.googleapis.com",
    private val client: OkHttpClient = clientParDefaut,
    private val promptSystemeChoix: String = "",
    private val gabaritChoix: (texte: String) -> String = { it },
) {

    suspend fun reformuler(mot: String, source: SourceJwOrg): ReponseIa = withContext(Dispatchers.IO) {
        when (val r = envoyer(gabaritModeA(mot, source.url, source.texte))) {
            is Reponse.Refus -> ReponseIa.Refus
            is Reponse.Texte -> ReponseIa.Texte(r.texte)
        }
    }

    suspend fun classer(mot: String): ReponseIa = withContext(Dispatchers.IO) {
        when (val r = envoyer(gabaritModeB(mot))) {
            is Reponse.Refus -> ReponseIa.Refus
            is Reponse.Texte -> analyserClassification(r.texte)
        }
    }

    /**
     * Les mots d'un texte qu'un enfant de 8 ans risque de ne pas comprendre. Le modèle ne fait
     * que CHOISIR des mots du texte, il n'explique rien : les explications viennent ensuite de jw.org.
     */
    suspend fun motsDifficiles(texte: String): List<String> = withContext(Dispatchers.IO) {
        when (val r = envoyer(gabaritChoix(texte), promptSystemeChoix.ifBlank { promptSysteme })) {
            is Reponse.Refus -> emptyList()
            is Reponse.Texte -> analyserMotsDifficiles(r.texte, texte)
        }
    }

    private sealed class Reponse {
        data class Texte(val texte: String) : Reponse()
        object Refus : Reponse()
    }

    private fun envoyer(prompt: String, systeme: String = promptSysteme): Reponse {
        val corps = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(texte(systeme))))
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(texte(prompt))),
                ),
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("maxOutputTokens", MAX_TOKENS)
                    // La réflexion est décomptée de maxOutputTokens et ne peut pas être
                    // coupée sur les modèles 3.x ; LOW est le minimum accepté par Flash
                    // comme par Flash-Lite. Sans cela elle épuise le budget et la
                    // réponse revient vide. Énumération en majuscules, objet imbriqué.
                    .put("thinkingConfig", JSONObject().put("thinkingLevel", "LOW")),
            )
            .toString()

        val requete = Request.Builder()
            .url("$urlBase/v1beta/models/$modele:generateContent")
            .header("x-goog-api-key", apiKey)
            .header("content-type", "application/json")
            .post(corps.toRequestBody(JSON))
            .build()

        val brut = try {
            client.newCall(requete).execute().use { reponse ->
                val corpsReponse = reponse.body?.string().orEmpty()
                if (!reponse.isSuccessful) {
                    val message = messageApi(corpsReponse)
                    throw ErreurIa(genrePour(reponse.code, message), "HTTP ${reponse.code} · $message")
                }
                corpsReponse
            }
        } catch (e: ErreurIa) {
            throw e
        } catch (e: IOException) {
            throw ErreurIa(ErreurIa.Genre.PAS_INTERNET, e.message, e)
        }

        return lire(brut)
    }

    companion object {
        /**
         * Un seul client pour toute l'appli : les connexions vers Gemini sont réutilisées
         * (avant, un client neuf était créé à chaque explication).
         */
        val clientParDefaut: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        /** Flash stable le plus récent : meilleur français, palier gratuit. */
        const val MODELE_FLASH = "gemini-3.8-flash"
        /** Le plus rapide et le plus économique. */
        const val MODELE_FLASH_LITE = "gemini-3.5-flash-lite"
        const val MODELE_DEFAUT = MODELE_FLASH

        /** Doit couvrir la réflexion en plus du texte, sinon la réponse revient tronquée. */
        private const val MAX_TOKENS = 2048
        private const val MARQUEUR_COURANT = "COURANT"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /** Raisons pour lesquelles Gemini n'a pas produit de texte exploitable. */
        private val FINS_SANS_TEXTE =
            setOf("SAFETY", "BLOCKLIST", "PROHIBITED_CONTENT", "RECITATION", "SPII", "OTHER")

        private fun texte(valeur: String) = JSONObject().put("text", valeur)

        private fun genrePour(code: Int, message: String): ErreurIa.Genre = when {
            code == 401 || code == 403 -> ErreurIa.Genre.CLE_INVALIDE
            // Gemini renvoie 400 INVALID_ARGUMENT quand la clé est mal formée.
            code == 400 && message.contains("API key", ignoreCase = true) -> ErreurIa.Genre.CLE_INVALIDE
            code == 429 -> ErreurIa.Genre.TROP_DE_DEMANDES
            else -> ErreurIa.Genre.AUTRE
        }

        /** Extrait `error.message` de la réponse d'erreur ; sinon renvoie le corps tronqué. */
        private fun messageApi(corps: String): String {
            val direct = try {
                JSONObject(corps).optJSONObject("error")?.optString("message")
            } catch (_: Exception) {
                null
            }
            return direct?.takeIf { it.isNotBlank() } ?: corps.take(300).ifBlank { "réponse vide" }
        }

        /**
         * Lit la réponse du mode B. Tout ce qui n'est pas un « COURANT » suivi d'une
         * explication est traité comme théocratique : en cas de doute, l'appli va
         * chercher un texte jw.org ou renvoie vers un Témoin, elle n'invente rien.
         */
        fun analyserClassification(reponse: String): ReponseIa.Classification {
            val texte = reponse.trim()
            val premiereLigne = texte.lineSequence().firstOrNull()?.trim()?.uppercase().orEmpty()
            if (!premiereLigne.startsWith(MARQUEUR_COURANT)) {
                return ReponseIa.Classification(theocratique = true, explication = "")
            }
            val explication = texte.substringAfter('\n', "").trim()
            return if (explication.isEmpty()) ReponseIa.Classification(theocratique = true, explication = "")
            else ReponseIa.Classification(theocratique = false, explication = explication)
        }

        /**
         * Une ligne = un mot. On ne garde que des mots (4 lettres ou plus) qui figurent vraiment
         * dans [texte] : le modèle peut se tromper ou inventer. Au plus 12, sans doublon.
         */
        fun analyserMotsDifficiles(reponse: String, texte: String): List<String> {
            val present = texte.replace(' ', ' ').replace('’', '\'').lowercase()
            return reponse.lineSequence()
                .map {
                    it.replace('’', '\'').lowercase()
                        .replace(Regex("^[\\s\\-*•\\d.)]+"), "")
                        .trim(' ', '"', '«', '»', '.', ',', ';', ':', ' ')
                }
                .filter { it.length >= 4 && Regex("^\\p{L}+(?:[-']\\p{L}+)*$").matches(it) }
                .filter { Regex("(?<!\\p{L})${Regex.escape(it)}(?!\\p{L})").containsMatchIn(present) }
                .distinct()
                .take(12)
                .toList()
        }

        private fun lire(brut: String): Reponse {
            val racine = try {
                JSONObject(brut)
            } catch (e: Exception) {
                throw ErreurIa(ErreurIa.Genre.AUTRE, "réponse illisible : ${brut.take(200)}", e)
            }

            // Prompt bloqué en amont : aucun candidat n'est renvoyé.
            if (racine.optJSONObject("promptFeedback")?.optString("blockReason")?.isNotEmpty() == true) {
                return Reponse.Refus
            }

            val candidat = racine.optJSONArray("candidates")?.optJSONObject(0) ?: return Reponse.Refus
            if (candidat.optString("finishReason") in FINS_SANS_TEXTE) return Reponse.Refus

            val parts = candidat.optJSONObject("content")?.optJSONArray("parts") ?: return Reponse.Refus
            val texte = buildString {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val valeur = part.optString("text")
                    if (valeur.isEmpty()) continue
                    if (isNotEmpty()) append("\n")
                    append(valeur)
                }
            }.trim()
            return if (texte.isEmpty()) Reponse.Refus else Reponse.Texte(texte)
        }
    }
}
