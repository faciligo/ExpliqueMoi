package org.famille.expliquemoi.data.cache

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Un mot déjà expliqué : évite de repayer l'appel, alimente l'historique et sert de matière à
 * « Réviser mes mots » (boîtes de Leitner : bonne réponse → boîte suivante et révision plus
 * lointaine ; mauvaise réponse → retour en boîte 1).
 */
@Entity(tableName = "mots")
data class MotExplique(
    @PrimaryKey val mot: String,
    val explication: String,
    val sourceUrl: String?,
    /**
     * "A" = reformulation d'un texte jw.org, "B" = mot courant, "T" = « demande à un Témoin »,
     * "R" = texte jw.org trouvé mais le modèle n'a pas pu le reformuler (message « Demande à un Témoin »).
     */
    val mode: String,
    val date: Long,
    @ColumnInfo(defaultValue = "1") val boite: Int = 1,
    /** 0 = à revoir tout de suite (mots expliqués avant l'arrivée de la révision). */
    @ColumnInfo(defaultValue = "0") val prochaineRevision: Long = 0,
    @ColumnInfo(defaultValue = "0") val reussites: Int = 0,
    @ColumnInfo(defaultValue = "0") val echecs: Int = 0,
    /**
     * 0 = préparé en arrière-plan depuis « Texte du jour » mais jamais ouvert par l'enfant :
     * absent de « Mes derniers mots » et du quiz tant qu'il ne l'a pas regardé.
     */
    @ColumnInfo(defaultValue = "1") val vu: Int = 1,
)

@Dao
interface MotDao {
    @Query("SELECT * FROM mots WHERE mot = :mot LIMIT 1")
    suspend fun trouver(mot: String): MotExplique?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enregistrer(m: MotExplique)

    @Query("UPDATE mots SET vu = 1 WHERE mot = :mot AND vu = 0")
    suspend fun marquerVu(mot: String)

    @Query("SELECT * FROM mots ORDER BY date DESC LIMIT :limite")
    suspend fun recents(limite: Int): List<MotExplique>

    /** La liste « Mes derniers mots » de l'accueil : seulement les mots qui ont eu une définition. */
    @Query("SELECT * FROM mots WHERE vu = 1 AND mode NOT IN ('T', 'R') AND explication != '' ORDER BY date DESC LIMIT :limite")
    suspend fun recentsDefinis(limite: Int): List<MotExplique>

    /** Les refus enregistrés avant l'existence du mode « R » portaient le mode « A » avec le message pour texte. */
    @Query("UPDATE mots SET mode = 'R' WHERE mode = 'A' AND explication = :message")
    suspend fun marquerRefus(message: String)

    @Query("SELECT COUNT(*) FROM mots WHERE vu = 1 AND date >= :depuis")
    suspend fun compterDepuis(depuis: Long): Int

    /**
     * Les mots qui ont une vraie définition. Exclus : « T » (Demande à un Témoin, texte vide) et « R »
     * (le modèle a refusé : le texte enregistré n'est que le message « Demande à un Témoin… »).
     */
    @Query("SELECT * FROM mots WHERE vu = 1 AND mode NOT IN ('T', 'R') AND explication != '' ORDER BY date DESC")
    suspend fun revisables(): List<MotExplique>

    @Query("SELECT COUNT(*) FROM mots WHERE vu = 1 AND mode NOT IN ('T', 'R') AND explication != ''")
    suspend fun compterRevisables(): Int

    @Query(
        "SELECT * FROM mots WHERE vu = 1 AND mode NOT IN ('T', 'R') AND explication != '' AND prochaineRevision <= :maintenant " +
            "ORDER BY prochaineRevision ASC LIMIT :limite"
    )
    suspend fun aRevoir(maintenant: Long, limite: Int): List<MotExplique>

    @Query("DELETE FROM mots WHERE mot = :mot")
    suspend fun supprimer(mot: String)

    @Query("DELETE FROM mots")
    suspend fun toutSupprimer()
}

@Database(entities = [MotExplique::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun motDao(): MotDao

    companion object {
        /** Ajoute le suivi de révision sans perdre les mots déjà appris. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mots ADD COLUMN boite INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE mots ADD COLUMN prochaineRevision INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mots ADD COLUMN reussites INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mots ADD COLUMN echecs INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Ajoute `vu` : les mots déjà là ont tous été regardés par l'enfant. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mots ADD COLUMN vu INTEGER NOT NULL DEFAULT 1")
            }
        }
    }
}
