package com.jiro.visualbrowser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

data class Bookmark(val id: Long, val title: String, val url: String, val createdAt: Long)
data class HistoryEntry(val id: Long, val title: String, val url: String, val visitedAt: Long)


data class CrawlerTask(
    val id: Long,
    val name: String,
    val urlPattern: String,
    val startNum: Int,
    val endNum: Int,
    val currentNum: Int,
    val status: String,
    val createdAt: Long,
    val jsEnabled: Boolean,
    val showTab: Boolean,
    val displayMode: String,
    val viewportWidth: Int,
    val viewportHeight: Int
)

data class CrawlerImage(
    val id: Long,
    val taskId: Long,
    val filePath: String,
    val sourceUrl: String,
    val fileSize: Long,
    val savedAt: Long
)

class BrowserDbHelper(private val context: Context) {

    companion object {
        private const val DATABASE_NAME = "browser.db"
        private const val DATABASE_VERSION = 6

        private const val TABLE_BOOKMARKS = "bookmarks"
        private const val COLUMN_ID = "id"
        private const val COLUMN_TITLE = "title"
        private const val COLUMN_URL = "url"
        private const val COLUMN_CREATED_AT = "created_at"

        private const val TABLE_HISTORY = "history"
        private const val COLUMN_VISITED_AT = "visited_at"

        private const val TABLE_CACHE = "cache"
        private const val COLUMN_URL_HASH = "url_hash"
        private const val COLUMN_FILE_PATH = "file_path"
        private const val COLUMN_CONTENT_TYPE = "content_type"
        private const val COLUMN_SIZE = "size"
        private const val COLUMN_CACHED_AT = "cached_at"
        private const val COLUMN_CATEGORY = "category"

        private const val TABLE_CRAWLER_HISTORY = "crawler_history"
        private const val COLUMN_CRAWLED_URL = "url"
        private const val COLUMN_CRAWLED_AT = "visited_at"
    }

    private var currentPath: String = getDatabasePath()
    private var helper: Helper = Helper(context, currentPath)

    private fun getDatabasePath(): String {
        val settingsManager = SettingsManager(context)
        var folder = settingsManager.databaseFolder
        val defaultFolder = settingsManager.getDefaultDatabaseFolder()

        // Check if database path is safe (internal storage)
        val internalRoot = context.filesDir.parentFile?.absolutePath ?: ""
        val isSafe = (folder == defaultFolder) || (internalRoot.isNotEmpty() && folder.startsWith(internalRoot))

        if (!isSafe) {
            // Migrate database if it exists in the unsafe location
            val oldDbFile = File(folder, DATABASE_NAME)
            val newDbFile = File(defaultFolder, DATABASE_NAME)
            
            if (oldDbFile.exists() && oldDbFile.absolutePath != newDbFile.absolutePath) {
                val filesToMove = listOf(DATABASE_NAME, "$DATABASE_NAME-journal", "$DATABASE_NAME-wal", "$DATABASE_NAME-shm")
                val defaultFolderFile = File(defaultFolder)
                if (!defaultFolderFile.exists()) {
                    defaultFolderFile.mkdirs()
                }
                for (fileName in filesToMove) {
                    val srcFile = File(folder, fileName)
                    if (srcFile.exists()) {
                        val destFile = File(defaultFolderFile, fileName)
                        try {
                            if (destFile.exists()) {
                                destFile.delete()
                            }
                            srcFile.inputStream().use { input ->
                                destFile.outputStream().use { output ->
                                    input.copyTo(output)
                                }
                            }
                            srcFile.delete()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            }
            settingsManager.databaseFolder = defaultFolder
            folder = defaultFolder
        }

        val folderFile = File(folder)
        if (!folderFile.exists()) {
            folderFile.mkdirs()
        }
        return File(folderFile, DATABASE_NAME).absolutePath
    }

    @Synchronized
    private fun getHelper(): Helper {
        val path = getDatabasePath()
        if (path != currentPath) {
            helper.close()
            currentPath = path
            helper = Helper(context, currentPath)
        }
        return helper
    }

    val writableDatabase: SQLiteDatabase
        get() = getHelper().writableDatabase

    val readableDatabase: SQLiteDatabase
        get() = getHelper().readableDatabase

    fun close() {
        helper.close()
    }

    private class Helper(context: Context, dbPath: String) :
        SQLiteOpenHelper(context, dbPath, null, DATABASE_VERSION) {

        override fun onCreate(db: SQLiteDatabase) {
            val createBookmarksTable = """
                CREATE TABLE $TABLE_BOOKMARKS (
                    $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                    $COLUMN_TITLE TEXT,
                    $COLUMN_URL TEXT UNIQUE,
                    $COLUMN_CREATED_AT INTEGER
                )
            """.trimIndent()

            val createHistoryTable = """
                CREATE TABLE $TABLE_HISTORY (
                    $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                    $COLUMN_TITLE TEXT,
                    $COLUMN_URL TEXT,
                    $COLUMN_VISITED_AT INTEGER
                )
            """.trimIndent()

            val createCrawlerHistoryTable = """
                CREATE TABLE $TABLE_CRAWLER_HISTORY (
                    $COLUMN_CRAWLED_URL TEXT PRIMARY KEY,
                    $COLUMN_CRAWLED_AT INTEGER
                )
            """.trimIndent()

            val createCrawlerTasksTable = """
                CREATE TABLE IF NOT EXISTS crawler_tasks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT,
                    url_pattern TEXT,
                    start_num INTEGER,
                    end_num INTEGER,
                    current_num INTEGER,
                    status TEXT,
                    created_at INTEGER,
                    js_enabled INTEGER DEFAULT 1,
                    show_tab INTEGER DEFAULT 1,
                    display_mode TEXT DEFAULT 'MOBILE',
                    viewport_width INTEGER DEFAULT 1920,
                    viewport_height INTEGER DEFAULT 1080
                )
            """.trimIndent()

            val createCrawlerImagesTable = """
                CREATE TABLE IF NOT EXISTS crawler_images (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    task_id INTEGER,
                    file_path TEXT,
                    source_url TEXT,
                    file_size INTEGER,
                    saved_at INTEGER
                )
            """.trimIndent()

            db.execSQL(createBookmarksTable)
            db.execSQL(createHistoryTable)
            db.execSQL(createCrawlerHistoryTable)
            db.execSQL(createCrawlerTasksTable)
            db.execSQL(createCrawlerImagesTable)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 3) {
                val createCrawlerHistoryTable = """
                    CREATE TABLE IF NOT EXISTS $TABLE_CRAWLER_HISTORY (
                        $COLUMN_CRAWLED_URL TEXT PRIMARY KEY,
                        $COLUMN_CRAWLED_AT INTEGER
                    )
                """.trimIndent()
                db.execSQL(createCrawlerHistoryTable)
            }
            if (oldVersion < 4) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS crawler_tasks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        name TEXT,
                        url_pattern TEXT,
                        start_num INTEGER,
                        end_num INTEGER,
                        current_num INTEGER,
                        status TEXT,
                        created_at INTEGER,
                        js_enabled INTEGER DEFAULT 1,
                        show_tab INTEGER DEFAULT 1,
                        display_mode TEXT DEFAULT 'MOBILE',
                        viewport_width INTEGER DEFAULT 1920,
                        viewport_height INTEGER DEFAULT 1080
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS crawler_images (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        task_id INTEGER,
                        file_path TEXT,
                        source_url TEXT,
                        file_size INTEGER,
                        saved_at INTEGER
                    )
                """.trimIndent())
            }
            if (oldVersion < 5) {
                try {
                    db.execSQL("ALTER TABLE crawler_tasks ADD COLUMN js_enabled INTEGER DEFAULT 1")
                } catch (e: Exception) { e.printStackTrace() }
                try {
                    db.execSQL("ALTER TABLE crawler_tasks ADD COLUMN show_tab INTEGER DEFAULT 1")
                } catch (e: Exception) { e.printStackTrace() }
            }
            if (oldVersion < 6) {
                try {
                    db.execSQL("ALTER TABLE crawler_tasks ADD COLUMN display_mode TEXT DEFAULT 'MOBILE'")
                } catch (e: Exception) { e.printStackTrace() }
                try {
                    db.execSQL("ALTER TABLE crawler_tasks ADD COLUMN viewport_width INTEGER DEFAULT 1920")
                } catch (e: Exception) { e.printStackTrace() }
                try {
                    db.execSQL("ALTER TABLE crawler_tasks ADD COLUMN viewport_height INTEGER DEFAULT 1080")
                } catch (e: Exception) { e.printStackTrace() }
            }
        }
    }

    // Bookmarks Operations
    fun addBookmark(title: String, url: String): Boolean {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_TITLE, title)
            put(COLUMN_URL, url)
            put(COLUMN_CREATED_AT, System.currentTimeMillis())
        }
        val result = db.insertWithOnConflict(
            TABLE_BOOKMARKS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
        return result != -1L
    }

    fun deleteBookmark(url: String): Boolean {
        val db = writableDatabase
        val result = db.delete(TABLE_BOOKMARKS, "$COLUMN_URL = ?", arrayOf(url))
        return result > 0
    }

    fun isBookmarked(url: String): Boolean {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_BOOKMARKS,
            arrayOf(COLUMN_ID),
            "$COLUMN_URL = ?",
            arrayOf(url),
            null, null, null
        )
        val exists = cursor.count > 0
        cursor.close()
        return exists
    }

    fun getBookmarks(): List<Bookmark> {
        val list = mutableListOf<Bookmark>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_BOOKMARKS,
            null, null, null, null, null,
            "$COLUMN_CREATED_AT DESC"
        )
        with(cursor) {
            while (moveToNext()) {
                val id = getLong(getColumnIndexOrThrow(COLUMN_ID))
                val title = getString(getColumnIndexOrThrow(COLUMN_TITLE))
                val url = getString(getColumnIndexOrThrow(COLUMN_URL))
                val createdAt = getLong(getColumnIndexOrThrow(COLUMN_CREATED_AT))
                list.add(Bookmark(id, title, url, createdAt))
            }
            close()
        }
        return list
    }

    // History Operations
    fun addHistory(title: String, url: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_TITLE, title)
            put(COLUMN_URL, url)
            put(COLUMN_VISITED_AT, System.currentTimeMillis())
        }
        db.insert(TABLE_HISTORY, null, values)
    }

    fun getHistory(): List<HistoryEntry> {
        val list = mutableListOf<HistoryEntry>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_HISTORY,
            null, null, null, null, null,
            "$COLUMN_VISITED_AT DESC"
        )
        with(cursor) {
            while (moveToNext()) {
                val id = getLong(getColumnIndexOrThrow(COLUMN_ID))
                val title = getString(getColumnIndexOrThrow(COLUMN_TITLE))
                val url = getString(getColumnIndexOrThrow(COLUMN_URL))
                val visitedAt = getLong(getColumnIndexOrThrow(COLUMN_VISITED_AT))
                list.add(HistoryEntry(id, title, url, visitedAt))
            }
            close()
        }
        return list
    }

    fun clearHistory() {
        val db = writableDatabase
        db.delete(TABLE_HISTORY, null, null)
    }

    fun deleteHistorySince(sinceMillis: Long) {
        val db = writableDatabase
        db.delete(TABLE_HISTORY, "$COLUMN_VISITED_AT >= ?", arrayOf(sinceMillis.toString()))
    }



    // Crawler Operations
    fun addCrawlerVisited(url: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_CRAWLED_URL, url)
            put(COLUMN_CRAWLED_AT, System.currentTimeMillis())
        }
        db.insertWithOnConflict(
            TABLE_CRAWLER_HISTORY,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun isCrawlerVisited(url: String): Boolean {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_CRAWLER_HISTORY,
            arrayOf(COLUMN_CRAWLED_URL),
            "$COLUMN_CRAWLED_URL = ?",
            arrayOf(url),
            null, null, null
        )
        val exists = cursor.count > 0
        cursor.close()
        return exists
    }

    fun clearCrawlerHistory() {
        val db = writableDatabase
        db.delete(TABLE_CRAWLER_HISTORY, null, null)
    }

    // New History Operations for Requirement 3
    fun deleteHistoryEntry(id: Long): Boolean {
        val db = writableDatabase
        val result = db.delete(TABLE_HISTORY, "$COLUMN_ID = ?", arrayOf(id.toString()))
        return result > 0
    }

    fun deleteHistoryByUrl(url: String): Boolean {
        val db = writableDatabase
        val result = db.delete(TABLE_HISTORY, "$COLUMN_URL = ?", arrayOf(url))
        return result > 0
    }

    fun getFrequentlyVisited(): List<HistoryEntry> {
        val list = mutableListOf<HistoryEntry>()
        val db = readableDatabase
        val query = """
            SELECT MIN($COLUMN_ID) as id, $COLUMN_TITLE, $COLUMN_URL, COUNT(*) as c 
            FROM $TABLE_HISTORY 
            GROUP BY $COLUMN_URL 
            HAVING c >= 5 
            ORDER BY c DESC
        """.trimIndent()
        
        val cursor = db.rawQuery(query, null)
        with(cursor) {
            while (moveToNext()) {
                val id = getLong(0)
                val title = getString(1)
                val url = getString(2)
                list.add(HistoryEntry(id, title, url, System.currentTimeMillis()))
            }
            close()
        }
        return list
    }

    // Parametric Crawler Operations
    fun addCrawlerTask(name: String, urlPattern: String, startNum: Int, endNum: Int, jsEnabled: Boolean, showTab: Boolean, displayMode: String, viewportWidth: Int, viewportHeight: Int): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("name", name)
            put("url_pattern", urlPattern)
            put("start_num", startNum)
            put("end_num", endNum)
            put("current_num", startNum)
            put("status", "PENDING")
            put("created_at", System.currentTimeMillis())
            put("js_enabled", if (jsEnabled) 1 else 0)
            put("show_tab", if (showTab) 1 else 0)
            put("display_mode", displayMode)
            put("viewport_width", viewportWidth)
            put("viewport_height", viewportHeight)
        }
        return db.insert("crawler_tasks", null, values)
    }

    fun updateCrawlerTaskProgress(taskId: Long, currentNum: Int, status: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("current_num", currentNum)
            put("status", status)
        }
        db.update("crawler_tasks", values, "id = ?", arrayOf(taskId.toString()))
    }

    fun updateCrawlerTaskStatus(taskId: Long, status: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("status", status)
        }
        db.update("crawler_tasks", values, "id = ?", arrayOf(taskId.toString()))
    }

    /**
     * updateCrawlerTaskSettings
     *
     * 目的: 自動巡回タスクの設定パラメータ（URLパターン、開始/終了値、JS有無、表示状態、解像度等）を更新します。
     *
     * @param taskId 対象のタスクID
     * @param urlPattern URLパターン文字列
     * @param startNum 開始数値
     * @param endNum 終了数値
     * @param jsEnabled JavaScriptの有効有無
     * @param showTab 巡回中のタブ表示有無
     * @param displayMode 端末エミュレーションモード
     * @param viewportWidth デバイスの幅
     * @param viewportHeight デバイスの高さ
     */
    fun updateCrawlerTaskSettings(
        taskId: Long,
        urlPattern: String,
        startNum: Int,
        endNum: Int,
        jsEnabled: Boolean,
        showTab: Boolean,
        displayMode: String,
        viewportWidth: Int,
        viewportHeight: Int
    ): Boolean {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("url_pattern", urlPattern)
            put("start_num", startNum)
            put("end_num", endNum)
            put("js_enabled", if (jsEnabled) 1 else 0)
            put("show_tab", if (showTab) 1 else 0)
            put("display_mode", displayMode)
            put("viewport_width", viewportWidth)
            put("viewport_height", viewportHeight)
        }
        return db.update("crawler_tasks", values, "id = ?", arrayOf(taskId.toString())) > 0
    }

    fun getCrawlerTasks(): List<CrawlerTask> {
        val list = mutableListOf<CrawlerTask>()
        val db = readableDatabase
        val cursor = db.query(
            "crawler_tasks",
            null, null, null, null, null,
            "created_at DESC"
        )
        with(cursor) {
            while (moveToNext()) {
                list.add(
                    CrawlerTask(
                        id = getLong(getColumnIndexOrThrow("id")),
                        name = getString(getColumnIndexOrThrow("name")),
                        urlPattern = getString(getColumnIndexOrThrow("url_pattern")),
                        startNum = getInt(getColumnIndexOrThrow("start_num")),
                        endNum = getInt(getColumnIndexOrThrow("end_num")),
                        currentNum = getInt(getColumnIndexOrThrow("current_num")),
                        status = getString(getColumnIndexOrThrow("status")),
                        createdAt = getLong(getColumnIndexOrThrow("created_at")),
                        jsEnabled = getInt(getColumnIndexOrThrow("js_enabled")) == 1,
                        showTab = getInt(getColumnIndexOrThrow("show_tab")) == 1,
                        displayMode = getString(getColumnIndexOrThrow("display_mode")),
                        viewportWidth = getInt(getColumnIndexOrThrow("viewport_width")),
                        viewportHeight = getInt(getColumnIndexOrThrow("viewport_height"))
                    )
                )
            }
            close()
        }
        return list
    }

    fun getCrawlerTask(taskId: Long): CrawlerTask? {
        val db = readableDatabase
        val cursor = db.query(
            "crawler_tasks",
            null, "id = ?", arrayOf(taskId.toString()),
            null, null, null
        )
        var task: CrawlerTask? = null
        with(cursor) {
            if (moveToFirst()) {
                task = CrawlerTask(
                    id = getLong(getColumnIndexOrThrow("id")),
                    name = getString(getColumnIndexOrThrow("name")),
                    urlPattern = getString(getColumnIndexOrThrow("url_pattern")),
                    startNum = getInt(getColumnIndexOrThrow("start_num")),
                    endNum = getInt(getColumnIndexOrThrow("end_num")),
                    currentNum = getInt(getColumnIndexOrThrow("current_num")),
                    status = getString(getColumnIndexOrThrow("status")),
                    createdAt = getLong(getColumnIndexOrThrow("created_at")),
                    jsEnabled = getInt(getColumnIndexOrThrow("js_enabled")) == 1,
                    showTab = getInt(getColumnIndexOrThrow("show_tab")) == 1,
                    displayMode = getString(getColumnIndexOrThrow("display_mode")),
                    viewportWidth = getInt(getColumnIndexOrThrow("viewport_width")),
                    viewportHeight = getInt(getColumnIndexOrThrow("viewport_height"))
                )
            }
            close()
        }
        return task
    }

    fun resetRunningTasksToPaused() {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("status", "PAUSED")
        }
        db.update("crawler_tasks", values, "status = ?", arrayOf("RUNNING"))
    }

    fun getCrawlerTaskStatus(taskId: Long): String {
        val db = readableDatabase
        val cursor = db.query(
            "crawler_tasks",
            arrayOf("status"), "id = ?", arrayOf(taskId.toString()),
            null, null, null
        )
        var status = "PAUSED"
        with(cursor) {
            if (moveToFirst()) {
                status = getString(getColumnIndexOrThrow("status"))
            }
            close()
        }
        return status
    }

    fun getNextPendingCrawlerTask(): CrawlerTask? {
        val db = readableDatabase
        val cursor = db.query(
            "crawler_tasks",
            null, "status = ?", arrayOf("PENDING"),
            null, null, "created_at ASC", "1"
        )
        var task: CrawlerTask? = null
        with(cursor) {
            if (moveToFirst()) {
                task = CrawlerTask(
                    id = getLong(getColumnIndexOrThrow("id")),
                    name = getString(getColumnIndexOrThrow("name")),
                    urlPattern = getString(getColumnIndexOrThrow("url_pattern")),
                    startNum = getInt(getColumnIndexOrThrow("start_num")),
                    endNum = getInt(getColumnIndexOrThrow("end_num")),
                    currentNum = getInt(getColumnIndexOrThrow("current_num")),
                    status = getString(getColumnIndexOrThrow("status")),
                    createdAt = getLong(getColumnIndexOrThrow("created_at")),
                    jsEnabled = getInt(getColumnIndexOrThrow("js_enabled")) == 1,
                    showTab = getInt(getColumnIndexOrThrow("show_tab")) == 1,
                    displayMode = getString(getColumnIndexOrThrow("display_mode")),
                    viewportWidth = getInt(getColumnIndexOrThrow("viewport_width")),
                    viewportHeight = getInt(getColumnIndexOrThrow("viewport_height"))
                )
            }
            close()
        }
        return task
    }

    fun deleteCrawlerTask(taskId: Long): Boolean {
        val db = writableDatabase
        // Delete images first
        db.delete("crawler_images", "task_id = ?", arrayOf(taskId.toString()))
        val result = db.delete("crawler_tasks", "id = ?", arrayOf(taskId.toString()))
        return result > 0
    }

    fun addCrawlerImage(taskId: Long, filePath: String, sourceUrl: String, fileSize: Long): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("task_id", taskId)
            put("file_path", filePath)
            put("source_url", sourceUrl)
            put("file_size", fileSize)
            put("saved_at", System.currentTimeMillis())
        }
        return db.insert("crawler_images", null, values)
    }

    fun getCrawlerImages(taskId: Long): List<CrawlerImage> {
        val list = mutableListOf<CrawlerImage>()
        val db = readableDatabase
        val cursor = db.query(
            "crawler_images",
            null, "task_id = ?", arrayOf(taskId.toString()),
            null, null, "saved_at ASC"
        )
        with(cursor) {
            while (moveToNext()) {
                list.add(
                    CrawlerImage(
                        id = getLong(getColumnIndexOrThrow("id")),
                        taskId = getLong(getColumnIndexOrThrow("task_id")),
                        filePath = getString(getColumnIndexOrThrow("file_path")),
                        sourceUrl = getString(getColumnIndexOrThrow("source_url")),
                        fileSize = getLong(getColumnIndexOrThrow("file_size")),
                        savedAt = getLong(getColumnIndexOrThrow("saved_at"))
                    )
                )
            }
            close()
        }
        return list
    }

    fun getAllCrawlerImages(): List<CrawlerImage> {
        val list = mutableListOf<CrawlerImage>()
        val db = readableDatabase
        val cursor = db.query(
            "crawler_images",
            null, null, null, null, null, "saved_at DESC"
        )
        with(cursor) {
            while (moveToNext()) {
                list.add(
                    CrawlerImage(
                        id = getLong(getColumnIndexOrThrow("id")),
                        taskId = getLong(getColumnIndexOrThrow("task_id")),
                        filePath = getString(getColumnIndexOrThrow("file_path")),
                        sourceUrl = getString(getColumnIndexOrThrow("source_url")),
                        fileSize = getLong(getColumnIndexOrThrow("file_size")),
                        savedAt = getLong(getColumnIndexOrThrow("saved_at"))
                    )
                )
            }
            close()
        }
        return list
    }
}

