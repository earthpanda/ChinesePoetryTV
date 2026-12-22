package com.chinesepoetry.tv.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.os.SystemClock
import android.util.Log
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Owns only the replaceable content database. User data belongs in a separate store. */
class PoetryRepository(private val context: Context,private val flying: FlyingRepository=FlyingRepository(context)) {
    private val mutex = Mutex()
    private var contentDatabase: PoetryDatabase? = null

    private suspend fun database(): PoetryDatabase = mutex.withLock {
        contentDatabase ?: withContext(Dispatchers.IO) {
            val manifest = context.assets.open("content/poetry.json").bufferedReader().use { JSONObject(it.readText()) }
            val expected = manifest.getString("dataset_sha256")
            val path = context.getDatabasePath(DATABASE_NAME)
            if (path.exists()) {
                val installed = try {
                    SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                        db.rawQuery("SELECT value FROM dataset_metadata WHERE key=?", arrayOf("dataset_sha256")).use {
                            if (it.moveToFirst()) it.getString(0) else null
                        }
                    }
                } catch (_: SQLiteException) { null }
                if (installed != expected && !context.deleteDatabase(DATABASE_NAME)) {
                    error("Unable to refresh the content database")
                }
            }
            val created = Room.databaseBuilder(context, PoetryDatabase::class.java, DATABASE_NAME)
                .createFromAsset("content/poetry.db")
                .build()
            try {
                created.openHelper.writableDatabase
                contentDatabase = created
                created
            } catch (error: Exception) {
                created.close()
                throw error
            }
        }
    }

    private suspend fun <T> query(label: String, read: suspend (PoetryDao) -> T): T {
        val started = SystemClock.elapsedRealtime()
        return read(database().poems()).also {
            Log.d("PoetryQuery", "$label ${SystemClock.elapsedRealtime() - started}ms")
        }
    }

    suspend fun categories(kind: String): List<CategorySummary> = if(kind=="flying") flying.categories() else query("categories") {
        if (kind == "chain") it.gameCategories(kind) else it.categories(kind)
    }
    suspend fun works(categoryId: String, offset: Int) = query("works") { it.works(categoryId, PAGE_SIZE, offset) }
    suspend fun worksPage(categoryId: String,offset: Int): ContentPage<WorkSummary> = query("works page") {
        val rows=it.works(categoryId,PAGE_SIZE+1,offset)
        ContentPage(rows.take(PAGE_SIZE),rows.size>PAGE_SIZE)
    }
    suspend fun categoriesPage(kind: String,offset: Int): ContentPage<CategorySummary> {
        val rows=if(kind=="flying") flying.categories().drop(offset).take(PAGE_SIZE+1) else query("category page") {
            if(kind=="chain") it.gameCategoriesPage(kind,PAGE_SIZE+1,offset) else it.categoriesPage(kind,PAGE_SIZE+1,offset)
        }
        return ContentPage(rows.take(PAGE_SIZE),rows.size>PAGE_SIZE)
    }
    suspend fun work(id: String) = query("work") { it.work(id) }
    suspend fun summaries(ids: List<String>) = withContext(Dispatchers.IO) {
        query("library") { dao ->
            val rows=ids.distinct().chunked(400).flatMap { dao.summaries(it) }.associateBy { it.id }
            ids.distinct().mapNotNull { rows[it] }
        }
    }
    suspend fun nextQuestion(categoryId: String, previousId: String) = query("question") { it.nextQuestion(categoryId, previousId) }
    suspend fun unseenQuestion(categoryId: String, seenIds: List<String>) = query("round question") {
        if(seenIds.isEmpty()) it.nextQuestion(categoryId,"") else it.unseenQuestion(categoryId,seenIds)
    }
    suspend fun question(id: String) = query("question") { it.question(id) }
    suspend fun dailyCandidates() = query("daily") { it.shortWorks() }
    suspend fun search(text: String) = query("search") {
        it.search("%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%")
    }

    private fun searchPattern(text: String) = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

    suspend fun searchAuthors(text: String) = query("search authors") { it.searchAuthors(searchPattern(text)) }

    suspend fun searchPage(text: String, cursor: SearchCursor, size: Int = 20): SearchPage = query("search page") { dao ->
        require(size in 1..100)
        val pattern=searchPattern(text)
        val hits=mutableListOf<SearchHit>()
        var next=cursor
        if (!next.titleDone) {
            val found=dao.searchTitles(pattern,size+1,next.titleOffset)
            val page=found.take(size)
            hits.addAll(page.map { SearchHit(it,false) })
            next=next.copy(titleOffset=next.titleOffset+page.size,titleDone=found.size<=size)
        }
        val remaining=size-hits.size
        if (next.titleDone && !next.bodyDone && remaining>0) {
            val found=dao.searchBodies(pattern,text,remaining+1,next.bodyOffset)
            val page=found.take(remaining)
            hits.addAll(page.map { SearchHit(it,true) })
            next=next.copy(bodyOffset=next.bodyOffset+page.size,bodyDone=found.size<=remaining)
        }
        SearchPage(hits,next)
    }

    companion object {
        const val PAGE_SIZE = 20
        private const val DATABASE_NAME = "poetry-content.db"
    }
}
