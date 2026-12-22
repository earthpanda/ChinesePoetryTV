package com.chinesepoetry.tv.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "works", indices = [Index("author"), Index("title")])
data class Work(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val body: String,
    @ColumnInfo(name = "review_status") val reviewStatus: String,
    @ColumnInfo(name = "source_json") val sourceJson: String,
)

@Entity(tableName = "categories", indices = [Index(value = ["kind", "display_order"])])
data class Category(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    @ColumnInfo(name = "display_order") val displayOrder: Int,
)

@Entity(
    tableName = "work_categories",
    primaryKeys = ["work_id", "category_id"],
    foreignKeys = [
        ForeignKey(entity = Work::class, parentColumns = ["id"], childColumns = ["work_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Category::class, parentColumns = ["id"], childColumns = ["category_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["category_id", "display_order"])],
)
data class WorkCategory(
    @ColumnInfo(name = "work_id") val workId: String,
    @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "display_order") val displayOrder: Int,
)

@Entity(tableName = "dataset_metadata")
data class DatasetMetadata(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "game_questions", foreignKeys = [
    ForeignKey(entity = Category::class, parentColumns = ["id"], childColumns = ["category_id"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = Work::class, parentColumns = ["id"], childColumns = ["work_id"], onDelete = ForeignKey.CASCADE),
], indices = [Index("category_id"), Index("work_id")])
data class GameQuestion(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "work_id") val workId: String,
    val prompt: String,
    val answer: String,
    @ColumnInfo(name = "choices_json") val choicesJson: String,
    val explanation: String,
)

data class CategorySummary(val id: String, val name: String, val kind: String, val count: Int)
data class WorkSummary(val id: String, val title: String, val author: String, val preview: String)

@Dao
interface PoetryDao {
    @Query("SELECT id,title,author,substr(body,1,100) AS preview FROM works WHERE id IN (:ids)")
    suspend fun summaries(ids: List<String>): List<WorkSummary>

    @Query("SELECT * FROM works WHERE length(body) BETWEEN 20 AND 28 ORDER BY id LIMIT 160")
    suspend fun shortWorks(): List<Work>

    @Query("SELECT id,title,author,substr(body,1,70) AS preview FROM works WHERE title LIKE :pattern ESCAPE '\\' OR author LIKE :pattern ESCAPE '\\' OR body LIKE :pattern ESCAPE '\\' ORDER BY title,id LIMIT 40")
    suspend fun search(pattern: String): List<WorkSummary>

    @Query("SELECT id,title,author,substr(body,1,70) AS preview FROM works WHERE title LIKE :pattern ESCAPE '\\' ORDER BY title,id LIMIT :limit OFFSET :offset")
    suspend fun searchTitles(pattern: String, limit: Int, offset: Int): List<WorkSummary>

    @Query("SELECT id,title,author,substr(body,max(1,instr(body,:keyword)-12),length(:keyword)+48) AS preview FROM works WHERE body LIKE :pattern ESCAPE '\\' AND title NOT LIKE :pattern ESCAPE '\\' ORDER BY title,id LIMIT :limit OFFSET :offset")
    suspend fun searchBodies(pattern: String, keyword: String, limit: Int, offset: Int): List<WorkSummary>

    @Query("""SELECT c.id,c.name,c.kind,COUNT(wc.work_id) AS count FROM categories c
        JOIN work_categories wc ON c.id=wc.category_id WHERE c.kind='poet' AND c.name LIKE :pattern ESCAPE '\'
        GROUP BY c.id ORDER BY c.display_order""")
    suspend fun searchAuthors(pattern: String): List<CategorySummary>

    @Query("""SELECT c.id,c.name,c.kind,COUNT(wc.work_id) AS count FROM categories c
        JOIN work_categories wc ON c.id=wc.category_id
        WHERE c.kind=:kind GROUP BY c.id ORDER BY c.display_order""")
    suspend fun categories(kind: String): List<CategorySummary>

    @Query("""SELECT c.id,c.name,c.kind,COUNT(wc.work_id) AS count FROM categories c
        JOIN work_categories wc ON c.id=wc.category_id
        WHERE c.kind=:kind GROUP BY c.id ORDER BY c.display_order,c.id LIMIT :limit OFFSET :offset""")
    suspend fun categoriesPage(kind: String,limit: Int,offset: Int): List<CategorySummary>

    @Query("""SELECT w.id,w.title,w.author,substr(w.body,1,70) AS preview
        FROM work_categories wc JOIN works w ON w.id=wc.work_id
        WHERE wc.category_id=:categoryId ORDER BY wc.display_order,w.id LIMIT :limit OFFSET :offset""")
    suspend fun works(categoryId: String, limit: Int, offset: Int): List<WorkSummary>

    @Query("SELECT * FROM works WHERE id=:id LIMIT 1")
    suspend fun work(id: String): Work?

    @Query("""SELECT c.id,c.name,c.kind,COUNT(q.id) AS count FROM categories c
        JOIN game_questions q ON c.id=q.category_id
        WHERE c.kind=:kind GROUP BY c.id ORDER BY c.display_order""")
    suspend fun gameCategories(kind: String): List<CategorySummary>

    @Query("""SELECT c.id,c.name,c.kind,COUNT(q.id) AS count FROM categories c
        JOIN game_questions q ON c.id=q.category_id
        WHERE c.kind=:kind GROUP BY c.id ORDER BY c.display_order,c.id LIMIT :limit OFFSET :offset""")
    suspend fun gameCategoriesPage(kind: String,limit: Int,offset: Int): List<CategorySummary>

    @Query("SELECT * FROM game_questions WHERE category_id=:categoryId AND id!=:previousId ORDER BY RANDOM() LIMIT 1")
    suspend fun nextQuestion(categoryId: String, previousId: String): GameQuestion?

    @Query("SELECT * FROM game_questions WHERE category_id=:categoryId AND id NOT IN (:seenIds) ORDER BY RANDOM() LIMIT 1")
    suspend fun unseenQuestion(categoryId: String, seenIds: List<String>): GameQuestion?

    @Query("SELECT * FROM game_questions WHERE id=:id LIMIT 1")
    suspend fun question(id: String): GameQuestion?
}

@Database(entities = [Work::class, Category::class, WorkCategory::class, DatasetMetadata::class, GameQuestion::class], version = 2, exportSchema = true)
abstract class PoetryDatabase : RoomDatabase() {
    abstract fun poems(): PoetryDao
}
