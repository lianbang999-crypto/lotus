package org.foyue.lotus.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * A colour the user files records under: 家人, 修行, 工作…  The colour shows the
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

    /** Removes a category; its records stay, uncategorized. */
    @Transaction
    suspend fun delete(id: String) {
        uncategorize(id)
        deleteRow(id)
    }
}

/** The categories a new journal starts with. Ids are stable so the assistant and tests can name them. */
object DefaultCategories {
    val all = listOf(
        Category("family", "家人", "rose", 0, 0),
        Category("practice", "修行", "purple", 1, 0),
        Category("work", "工作", "blue", 2, 0),
        Category("health", "健康", "green", 3, 0),
        Category("life", "生活", "brown", 4, 0),
    )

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
