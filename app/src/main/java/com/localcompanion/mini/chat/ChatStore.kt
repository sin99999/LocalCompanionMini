package com.localcompanion.mini.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatLine(val role: String, val content: String, val imageJpeg: ByteArray? = null)

data class ConversationSummary(val id: Long, val title: String, val updatedAt: Long)

class ChatStore(context: Context) : SQLiteOpenHelper(context, "chat.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE conversations (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              character_id TEXT NOT NULL,
              title TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_conv_char ON conversations(character_id, updated_at DESC)")
        db.execSQL(
            """
            CREATE TABLE active_conv (
              character_id TEXT PRIMARY KEY,
              conversation_id INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE messages (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              conversation_id INTEGER NOT NULL,
              character_id TEXT NOT NULL,
              role TEXT NOT NULL,
              content TEXT NOT NULL,
              image_jpeg BLOB,
              created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_messages_conv ON messages(conversation_id, id)")
        db.execSQL("CREATE INDEX idx_messages_char ON messages(character_id, id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) migrateV2(db)
        if (oldVersion < 3) migrateV3(db)
    }

    private fun migrateV2(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE conversations (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              character_id TEXT NOT NULL,
              title TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_conv_char ON conversations(character_id, updated_at DESC)")
        db.execSQL(
            """
            CREATE TABLE active_conv (
              character_id TEXT PRIMARY KEY,
              conversation_id INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("ALTER TABLE messages ADD COLUMN conversation_id INTEGER NOT NULL DEFAULT 0")
        val now = System.currentTimeMillis()
        db.rawQuery("SELECT DISTINCT character_id FROM messages", null).use { chars ->
            while (chars.moveToNext()) {
                val characterId = chars.getString(0)
                db.execSQL(
                    "INSERT INTO conversations(character_id, title, created_at, updated_at) VALUES(?,?,?,?)",
                    arrayOf(characterId, ConversationTitle.MIGRATED, now, now),
                )
                val convId = db.compileStatement("SELECT last_insert_rowid()").simpleQueryForLong()
                db.execSQL(
                    "UPDATE messages SET conversation_id=? WHERE character_id=?",
                    arrayOf(convId, characterId),
                )
                db.execSQL(
                    "INSERT OR REPLACE INTO active_conv(character_id, conversation_id) VALUES(?,?)",
                    arrayOf(characterId, convId),
                )
            }
        }
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_messages_conv ON messages(conversation_id, id)")
    }

    private fun migrateV3(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN image_jpeg BLOB")
    }

    fun createConversation(characterId: String, title: String = ConversationTitle.NEW): Long {
        val now = System.currentTimeMillis()
        val id = writableDatabase.insert(
            "conversations",
            null,
            ContentValues().apply {
                put("character_id", characterId)
                put("title", title)
                put("created_at", now)
                put("updated_at", now)
            },
        )
        if (id > 0) setActive(characterId, id)
        return id
    }

    fun displayId(characterId: String): Long? {
        val existing = activeId(characterId)
        if (existing != null && conversationExists(existing)) return existing
        return latestId(characterId)
    }

    fun startFresh(characterId: String): Long {
        val existing = activeId(characterId)
        if (existing != null && conversationExists(existing)) {
            val title = titleOf(existing) ?: ConversationTitle.NEW
            if (ConversationTitle.reuseAsNew(title, messageCount(existing))) {
                return existing
            }
        }
        return createConversation(characterId)
    }

    fun activeId(characterId: String): Long? {
        readableDatabase.rawQuery(
            "SELECT conversation_id FROM active_conv WHERE character_id=?",
            arrayOf(characterId),
        ).use { c ->
            if (!c.moveToFirst()) return null
            return c.getLong(0)
        }
    }

    fun setActive(characterId: String, conversationId: Long) {
        writableDatabase.execSQL(
            "INSERT OR REPLACE INTO active_conv(character_id, conversation_id) VALUES(?,?)",
            arrayOf(characterId, conversationId),
        )
    }

    fun conversationExists(id: Long): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM conversations WHERE id=? LIMIT 1",
            arrayOf(id.toString()),
        ).use { return it.moveToFirst() }
    }

    fun activeOrCreate(characterId: String): Long {
        val existing = activeId(characterId)
        if (existing != null && conversationExists(existing)) return existing
        val latest = latestId(characterId)
        if (latest != null) {
            setActive(characterId, latest)
            return latest
        }
        return createConversation(characterId)
    }

    private fun titleOf(conversationId: Long): String? {
        readableDatabase.rawQuery(
            "SELECT title FROM conversations WHERE id=?",
            arrayOf(conversationId.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return null
            return c.getString(0)
        }
    }

    private fun messageCount(conversationId: Long): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM messages WHERE conversation_id=?",
            arrayOf(conversationId.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return 0
            return c.getInt(0)
        }
    }

    private fun latestId(characterId: String): Long? {
        readableDatabase.rawQuery(
            "SELECT id FROM conversations WHERE character_id=? ORDER BY updated_at DESC LIMIT 1",
            arrayOf(characterId),
        ).use { c ->
            if (!c.moveToFirst()) return null
            return c.getLong(0)
        }
    }

    fun listConversations(characterId: String): List<ConversationSummary> {
        val out = ArrayList<ConversationSummary>()
        readableDatabase.rawQuery(
            "SELECT id, title, updated_at FROM conversations WHERE character_id=? ORDER BY updated_at DESC",
            arrayOf(characterId),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(ConversationSummary(c.getLong(0), c.getString(1), c.getLong(2)))
            }
        }
        return out
    }

    fun add(
        conversationId: Long,
        characterId: String,
        role: String,
        content: String,
        imageJpeg: ByteArray? = null,
    ) {
        val now = System.currentTimeMillis()
        writableDatabase.insert(
            "messages",
            null,
            ContentValues().apply {
                put("conversation_id", conversationId)
                put("character_id", characterId)
                put("role", role)
                put("content", content)
                if (imageJpeg != null) put("image_jpeg", imageJpeg)
                put("created_at", now)
            },
        )
        writableDatabase.execSQL(
            "UPDATE conversations SET updated_at=? WHERE id=?",
            arrayOf(now, conversationId),
        )
        if (role == "user") fillTitleIfNeeded(conversationId, content)
    }

    private fun fillTitleIfNeeded(conversationId: Long, userText: String) {
        readableDatabase.rawQuery(
            "SELECT title FROM conversations WHERE id=?",
            arrayOf(conversationId.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return
            val title = c.getString(0)
            if (!ConversationTitle.needsFill(title)) return
        }
        writableDatabase.execSQL(
            "UPDATE conversations SET title=? WHERE id=?",
            arrayOf(ConversationTitle.fromUserText(userText), conversationId),
        )
    }

    fun recent(conversationId: Long, limit: Int): List<ChatLine> {
        val out = ArrayList<ChatLine>()
        readableDatabase.rawQuery(
            "SELECT role, content, image_jpeg FROM messages WHERE conversation_id=? ORDER BY id DESC LIMIT ?",
            arrayOf(conversationId.toString(), limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val jpeg = if (c.isNull(2)) null else c.getBlob(2)
                out.add(ChatLine(c.getString(0), c.getString(1), jpeg))
            }
        }
        return out.asReversed()
    }

    fun deleteConversation(characterId: String, conversationId: Long) {
        writableDatabase.execSQL("DELETE FROM messages WHERE conversation_id=?", arrayOf(conversationId))
        writableDatabase.execSQL("DELETE FROM conversations WHERE id=?", arrayOf(conversationId))
        val active = activeId(characterId)
        if (active == conversationId) {
            val latest = latestId(characterId)
            if (latest != null) setActive(characterId, latest)
            else writableDatabase.execSQL(
                "DELETE FROM active_conv WHERE character_id=?",
                arrayOf(characterId),
            )
        }
    }

    fun deleteCharacter(characterId: String) {
        writableDatabase.execSQL("DELETE FROM messages WHERE character_id=?", arrayOf(characterId))
        writableDatabase.execSQL("DELETE FROM conversations WHERE character_id=?", arrayOf(characterId))
        writableDatabase.execSQL("DELETE FROM active_conv WHERE character_id=?", arrayOf(characterId))
    }
}
