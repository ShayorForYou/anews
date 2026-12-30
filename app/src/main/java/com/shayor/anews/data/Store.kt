package com.shayor.anews.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

/** Everything kept on the phone. The app opens with what is in here and only then asks the network. */
class Store(context: Context) : SQLiteOpenHelper(context, "anews.db", null, 1) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE stories(url TEXT PRIMARY KEY, id INTEGER NOT NULL, title TEXT NOT NULL, summary TEXT NOT NULL, image TEXT, source TEXT NOT NULL, topic TEXT NOT NULL, " +
                "time INTEGER NOT NULL, author TEXT, saved INTEGER NOT NULL DEFAULT 0, read INTEGER NOT NULL DEFAULT 0, looked INTEGER NOT NULL DEFAULT 0)",
        )
        db.execSQL("CREATE INDEX stories_id ON stories(id)")
        db.execSQL("CREATE INDEX stories_time ON stories(time)")
        db.execSQL("CREATE TABLE bodies(url TEXT PRIMARY KEY, blocks TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE follows(id INTEGER PRIMARY KEY, title TEXT NOT NULL, shelf TEXT NOT NULL, progress INTEGER NOT NULL, alerts INTEGER NOT NULL, news INTEGER NOT NULL, added INTEGER NOT NULL, " +
                "changed INTEGER NOT NULL, dex TEXT, chapter TEXT, chapterAt INTEGER NOT NULL, chapterUrl TEXT, sequels TEXT, owed INTEGER NOT NULL, owedAt INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE events(key TEXT PRIMARY KEY, sort TEXT NOT NULL, titleId INTEGER NOT NULL, heading TEXT NOT NULL, text TEXT NOT NULL, image TEXT, url TEXT, time INTEGER NOT NULL, seen INTEGER NOT NULL DEFAULT 0)",
        )
        db.execSQL("CREATE INDEX events_time ON events(time)")
        db.execSQL("CREATE TABLE answers(key TEXT PRIMARY KEY, json TEXT NOT NULL, time INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private inline fun <T> transact(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            return block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    // Stories

    /** Adds new stories and refreshes known ones, leaving their time and the reader's marks alone. Returns the new ones. */
    fun merge(stories: List<Story>): List<Story> {
        if (stories.isEmpty()) return emptyList()
        val fresh = ArrayList<Story>()
        transact { db ->
            for (story in stories) {
                val row = ContentValues().apply {
                    put("url", story.url); put("id", story.id); put("title", story.title); put("summary", story.summary); put("image", story.image)
                    put("source", story.source); put("topic", story.topic.name); put("time", story.time); put("author", story.author)
                }
                if (db.insertWithOnConflict("stories", null, row, SQLiteDatabase.CONFLICT_IGNORE) >= 0) fresh += story
                else db.update("stories", ContentValues().apply {
                    put("title", story.title); put("summary", story.summary)
                    if (story.image != null) put("image", story.image)
                }, "url = ?", arrayOf(story.url))
            }
        }
        return fresh
    }

    fun since(time: Long): List<Story> = stories("time > ? ORDER BY time DESC LIMIT 900", "$time")
    fun saved(): List<Story> = stories("saved > 0 ORDER BY saved DESC")
    fun byId(id: Long): Story? = stories("id = ?", "$id").firstOrNull()

    /** Stories with every one of these words in the headline or the summary, the newest first. */
    fun search(words: List<String>): List<Story> {
        if (words.isEmpty()) return emptyList()
        val like = words.flatMap { word -> "%${word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")}%".let { listOf(it, it) } }
        return stories(words.joinToString(" AND ") { "(title LIKE ? ESCAPE '\\' OR summary LIKE ? ESCAPE '\\')" } + " ORDER BY time DESC LIMIT 120", *like.toTypedArray())
    }

    /** Recent stories without a picture whose page hasn't been asked for one yet. */
    fun bare(since: Long): List<Story> = stories("image IS NULL AND looked = 0 AND time > ? ORDER BY time DESC LIMIT 24", "$since")

    fun setImage(url: String, image: String?) = mark("stories", url) { if (image != null) put("image", image); put("looked", 1) }
    fun setSaved(url: String, at: Long) = mark("stories", url) { put("saved", at) }
    fun setRead(url: String, at: Long) = mark("stories", url) { put("read", at) }

    private inline fun mark(table: String, url: String, fill: ContentValues.() -> Unit) {
        writableDatabase.update(table, ContentValues().apply(fill), "url = ?", arrayOf(url))
    }

    fun body(url: String): String? = one("SELECT blocks FROM bodies WHERE url = ?", url)
    fun keepBody(url: String, blocks: String) = put("bodies") { put("url", url); put("blocks", blocks) }

    private fun stories(where: String, vararg args: String): List<Story> =
        rows("SELECT url, title, summary, image, source, topic, time, author, saved, read FROM stories WHERE $where", *args) { row ->
            Story(
                url = row.getString(0), title = row.getString(1), summary = row.getString(2), image = row.getString(3), source = row.getString(4), topic = Topic.of(row.getString(5)),
                time = row.getLong(6), author = row.getString(7), saved = row.getLong(8) > 0, read = row.getLong(9) > 0,
            )
        }

    // Follows

    fun follows(): List<Follow> = rows("SELECT title, shelf, progress, alerts, news, added, changed, dex, chapter, chapterAt, chapterUrl, sequels, owed, owedAt FROM follows") { row ->
        Follow(
            title = Title.read(JSONObject(row.getString(0))), shelf = Shelf.entries.find { it.name == row.getString(1) } ?: Shelf.Current, progress = row.getInt(2), alerts = row.getInt(3) != 0,
            news = row.getInt(4) != 0, added = row.getLong(5), changed = row.getLong(6), dex = row.getString(7), chapter = row.getString(8), chapterAt = row.getLong(9), chapterUrl = row.getString(10),
            sequels = row.getString(11)?.let { list -> list.split(',').mapNotNullTo(HashSet()) { it.toIntOrNull() } }, owed = row.getInt(12), owedAt = row.getLong(13),
        )
    }

    fun keep(follows: Collection<Follow>) = transact { db ->
        for (f in follows) db.insertWithOnConflict("follows", null, ContentValues().apply {
            put("id", f.id); put("title", f.title.write().toString()); put("shelf", f.shelf.name); put("progress", f.progress); put("alerts", f.alerts); put("news", f.news)
            put("added", f.added); put("changed", f.changed); put("dex", f.dex); put("chapter", f.chapter); put("chapterAt", f.chapterAt); put("chapterUrl", f.chapterUrl)
            put("sequels", f.sequels?.joinToString(",")); put("owed", f.owed); put("owedAt", f.owedAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun drop(id: Int) {
        writableDatabase.delete("follows", "id = ?", arrayOf("$id"))
    }

    // Events

    /** False if the reader was already told. */
    fun tell(event: Event): Boolean = writableDatabase.insertWithOnConflict("events", null, ContentValues().apply {
        put("key", event.key); put("sort", event.sort.name); put("titleId", event.titleId); put("heading", event.heading); put("text", event.text)
        put("image", event.image); put("url", event.url); put("time", event.time); put("seen", event.seen)
    }, SQLiteDatabase.CONFLICT_IGNORE) >= 0

    fun events(): List<Event> = rows("SELECT key, sort, titleId, heading, text, image, url, time, seen FROM events ORDER BY time DESC LIMIT 200") { row ->
        Event(
            row.getString(0), Event.Sort.entries.find { it.name == row.getString(1) } ?: Event.Sort.News, row.getInt(2), row.getString(3), row.getString(4), row.getString(5), row.getString(6),
            row.getLong(7), row.getInt(8) != 0,
        )
    }

    fun seen() {
        writableDatabase.update("events", ContentValues().apply { put("seen", 1) }, "seen = 0", null)
    }

    // Answers of the catalogue, kept as they came

    fun answer(key: String): Pair<String, Long>? = rows("SELECT json, time FROM answers WHERE key = ?", key) { it.getString(0) to it.getLong(1) }.firstOrNull()
    fun keepAnswer(key: String, json: String, time: Long) = put("answers") { put("key", key); put("json", json); put("time", time) }

    /** Old stories go, unless the reader saved them. */
    fun prune(now: Long) = transact { db ->
        db.delete("stories", "time < ? AND saved = 0", arrayOf("${now - 21 * DAY}"))
        db.delete("bodies", "url NOT IN (SELECT url FROM stories)", null)
        db.delete("events", "time < ?", arrayOf("${now - 60 * DAY}"))
        db.delete("answers", "time < ?", arrayOf("${now - 14 * DAY}"))
        Unit
    }

    private inline fun put(table: String, fill: ContentValues.() -> Unit) {
        writableDatabase.insertWithOnConflict(table, null, ContentValues().apply(fill), SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun one(sql: String, vararg args: String): String? = rows(sql, *args) { it.getString(0) }.firstOrNull()

    private inline fun <T> rows(sql: String, vararg args: String, read: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args).use { row -> ArrayList<T>(row.count).apply { while (row.moveToNext()) add(read(row)) } }
}
