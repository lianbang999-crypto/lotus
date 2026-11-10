package org.foyue.lotus.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * A colour the user files records under: 修行, 生活, or one of their own. The colour shows the
 * category on the calendar; the record's shape shows its type. A record with no
 * category is "未分類". [color] is a `CategoryColor` key.
 */
@Entity(tableName = "category")
data class Category(
    @PrimaryKey val id: String,
    val name: String,
    val color: String,
    val sortOrder: Int,
    val createdAt: Long,
)

@Dao
interface CategoryDao {
    @Query("SELECT * FROM category ORDER BY sortOrder, createdAt")
    fun all(): Flow<List<Category>>

    @Query("SELECT * FROM category ORDER BY sortOrder, createdAt")
    suspend fun allNow(): List<Category>

    @Upsert
    suspend fun save(category: Category)

    @Query("UPDATE record SET category = NULL WHERE category = :id")
    suspend fun uncategorize(id: String)

    @Query("DELETE FROM category WHERE id = :id")
    suspend fun deleteRow(id: String)

    /** Removes a category still as it was seeded ([id] and [name]) that no record is filed under; 1 when it did. */
    @Query("DELETE FROM category WHERE id = :id AND name = :name AND NOT EXISTS (SELECT 1 FROM record WHERE category = :id)")
    suspend fun dropUnused(id: String, name: String): Int

    /** Adds [category] unless one with its id is there already. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addIfMissing(category: Category)

    /** Removes a category; its records stay, uncategorized. */
    @Transaction
    suspend fun delete(id: String) {
        uncategorize(id)
        deleteRow(id)
    }
}

/**
 * The categories a journal starts with: 修行 and 生活, no more; any other is the user's own to make.
 * Ids are stable so the assistant and tests can name them.
 */
object DefaultCategories {
    val all = listOf(
        Category("practice", "修行", "c39", 0, 0),
        Category("life", "生活", "c03", 1, 0),
    )

    /** Seeded once in earlier versions; dropped by [tidy] only while unused and never renamed. */
    private val earlier = listOf("family" to "家人", "work" to "工作", "health" to "健康")

    /**
     * Brings a journal that started with the earlier defaults to these two, once: an earlier
     * default goes only if no record is filed under it and the user never renamed it; anything
     * holding records stays, as the user's own.
     */
    suspend fun tidy(dao: CategoryDao) {
        earlier.forEach { (id, name) -> dao.dropUnused(id, name) }
        all.forEach { dao.addIfMissing(it) }
    }

    /** Inserts the defaults, leaving any category with the same id alone. */
    fun seed(db: SupportSQLiteDatabase) {
        all.forEach { c ->
            db.execSQL(
                "INSERT OR IGNORE INTO category (id, name, color, sortOrder, createdAt) VALUES (?, ?, ?, ?, ?)",
                arrayOf<Any>(c.id, c.name, c.color, c.sortOrder, c.createdAt),
            )
        }
    }
}
