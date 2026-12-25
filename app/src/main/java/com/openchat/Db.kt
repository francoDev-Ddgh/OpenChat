package com.openchat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/** Adjunto guardado en la DB: nombre, tipo y, si es imagen, JPEG en base64. */
internal data class StoredAttachment(val name: String, val mime: String?, val data: String?)

internal data class StoredChat(val id: Long, val title: String, val hidden: Boolean, val updatedAt: Long)

internal data class StoredMessage(
    val id: Long,
    val chatId: Long,
    val role: String,
    val text: String,
    val attachments: List<StoredAttachment>,
    /** Pensamiento del modelo (solo lectura en UI; nunca se envía como contexto). */
    val thinking: String = ""
)

/**
 * Base de datos local (openchat.db): proveedores con su clave cifrada,
 * modelos de cada proveedor, chats y mensajes.
 */
internal class OpenChatDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "openchat.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE providers (
                id TEXT PRIMARY KEY, kind TEXT NOT NULL, name TEXT NOT NULL,
                base_url TEXT NOT NULL, path TEXT NOT NULL,
                api_key_enc TEXT NOT NULL, test_model TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE models (
                provider_id TEXT NOT NULL, model_id TEXT NOT NULL, alias TEXT NOT NULL,
                images INTEGER NOT NULL, videos INTEGER NOT NULL,
                files INTEGER NOT NULL, tools INTEGER NOT NULL,
                PRIMARY KEY (provider_id, model_id),
                FOREIGN KEY (provider_id) REFERENCES providers(id) ON DELETE CASCADE)"""
        )
        db.execSQL(
            """CREATE TABLE chats (
                id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL,
                hidden INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT, chat_id INTEGER NOT NULL,
                role TEXT NOT NULL, text TEXT NOT NULL, attachments TEXT NOT NULL,
                thinking TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                FOREIGN KEY (chat_id) REFERENCES chats(id) ON DELETE CASCADE)"""
        )
        db.execSQL("CREATE INDEX idx_messages_chat ON messages(chat_id, id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // v2: pensamiento del modelo guardado aparte del texto (nunca contexto).
            db.execSQL("ALTER TABLE messages ADD COLUMN thinking TEXT NOT NULL DEFAULT ''")
        } else {
            db.execSQL("DROP TABLE IF EXISTS messages")
            db.execSQL("DROP TABLE IF EXISTS chats")
            db.execSQL("DROP TABLE IF EXISTS models")
            db.execSQL("DROP TABLE IF EXISTS providers")
            onCreate(db)
        }
    }

    override fun onOpen(db: SQLiteDatabase) {
        db.execSQL("PRAGMA foreign_keys=ON")
    }

    // --- Proveedores y modelos -------------------------------------------------

    fun listProviders(): List<Custom> {
        val out = mutableListOf<Custom>()
        readableDatabase.query("providers", null, null, null, null, null, "rowid").use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                out += Custom(
                    id = id,
                    kind = runCatching { ApiKind.valueOf(c.getString(1)) }.getOrDefault(ApiKind.OpenAi),
                    name = c.getString(2),
                    baseUrl = c.getString(3),
                    path = c.getString(4),
                    key = Vault.open(c.getString(5)),
                    model = c.getString(6),
                    models = listModels(id)
                )
            }
        }
        return out
    }

    private fun listModels(providerId: String): List<Model> {
        val out = mutableListOf<Model>()
        readableDatabase.query(
            "models", null, "provider_id=?", arrayOf(providerId), null, null, "model_id"
        ).use { c ->
            while (c.moveToNext()) {
                out += Model(
                    id = c.getString(1), alias = c.getString(2),
                    images = c.getInt(3) == 1, videos = c.getInt(4) == 1,
                    files = c.getInt(5) == 1, tools = c.getInt(6) == 1
                )
            }
        }
        return out
    }

    /** Reemplaza todos los proveedores y modelos guardados (lista pequeña). */
    fun replaceProviders(list: List<Custom>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("models", null, null)
            writableDatabase.delete("providers", null, null)
            list.forEach { p ->
                writableDatabase.insert("providers", null, ContentValues().apply {
                    put("id", p.id); put("kind", p.kind.name); put("name", p.name)
                    put("base_url", p.baseUrl); put("path", p.path)
                    put("api_key_enc", Vault.seal(p.key)); put("test_model", p.model)
                })
                p.models.forEach { m ->
                    writableDatabase.insert("models", null, ContentValues().apply {
                        put("provider_id", p.id); put("model_id", m.id); put("alias", m.alias)
                        put("images", if (m.images) 1 else 0); put("videos", if (m.videos) 1 else 0)
                        put("files", if (m.files) 1 else 0); put("tools", if (m.tools) 1 else 0)
                    })
                }
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    // --- Chats y mensajes ------------------------------------------------------

    fun listChats(hidden: Boolean): List<StoredChat> {
        val out = mutableListOf<StoredChat>()
        readableDatabase.query(
            "chats", null, "hidden=?", arrayOf(if (hidden) "1" else "0"),
            null, null, "updated_at DESC, id DESC"
        ).use { c ->
            while (c.moveToNext()) {
                out += StoredChat(c.getLong(0), c.getString(1), c.getInt(2) == 1, c.getLong(4))
            }
        }
        return out
    }

    fun createChat(title: String, hidden: Boolean): Long {
        val now = System.currentTimeMillis()
        return writableDatabase.insert("chats", null, ContentValues().apply {
            put("title", title); put("hidden", if (hidden) 1 else 0)
            put("created_at", now); put("updated_at", now)
        })
    }

    fun getOrCreateHiddenChat(): Long {
        readableDatabase.query(
            "chats", arrayOf("id"), "hidden=1", null, null, null, "id", "1"
        ).use { c -> if (c.moveToFirst()) return c.getLong(0) }
        return createChat("Chat oculto", hidden = true)
    }

    fun listMessages(chatId: Long): List<StoredMessage> {
        val out = mutableListOf<StoredMessage>()
        readableDatabase.query(
            "messages", null, "chat_id=?", arrayOf(chatId.toString()), null, null, "id"
        ).use { c ->
            val thinkingIdx = c.getColumnIndex("thinking")
            while (c.moveToNext()) {
                out += StoredMessage(
                    id = c.getLong(0), chatId = chatId, role = c.getString(2),
                    text = c.getString(3), attachments = parseAttachments(c.getString(4)),
                    thinking = if (thinkingIdx >= 0) c.getString(thinkingIdx).orEmpty() else ""
                )
            }
        }
        return out
    }

    fun insertMessage(
        chatId: Long, role: String, text: String, attachments: List<StoredAttachment>,
        thinking: String = ""
    ): Long {
        val now = System.currentTimeMillis()
        writableDatabase.beginTransaction()
        try {
            val id = writableDatabase.insert("messages", null, ContentValues().apply {
                put("chat_id", chatId); put("role", role); put("text", text)
                put("attachments", attachmentsToJson(attachments).toString())
                put("thinking", thinking); put("created_at", now)
            })
            writableDatabase.update(
                "chats", ContentValues().apply { put("updated_at", now) },
                "id=?", arrayOf(chatId.toString())
            )
            writableDatabase.setTransactionSuccessful()
            return id
        } finally {
            writableDatabase.endTransaction()
        }
    }

    /**
     * Editar un mensaje del usuario borra de verdad el contexto posterior:
     * en una transacción se cambia su texto y se eliminan todos los mensajes
     * siguientes del chat. Los adjuntos del mensaje editado se conservan.
     */
    fun editUserMessage(chatId: Long, messageId: Long, newText: String) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.update(
                "messages", ContentValues().apply { put("text", newText) },
                "id=? AND chat_id=? AND role='user'",
                arrayOf(messageId.toString(), chatId.toString())
            )
            writableDatabase.delete(
                "messages", "chat_id=? AND id>?",
                arrayOf(chatId.toString(), messageId.toString())
            )
            writableDatabase.update(
                "chats",
                ContentValues().apply { put("updated_at", System.currentTimeMillis()) },
                "id=?", arrayOf(chatId.toString())
            )
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    /**
     * Sustituye una respuesta del asistente por otra en una transacción
     * (borra la anterior e inserta la nueva). Se llama solo tras recibir
     * la respuesta nueva, así un fallo de red no pierde la anterior.
     */
    fun replaceAssistantMessage(
        chatId: Long, oldId: Long, newText: String, newThinking: String = ""
    ): Long {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete(
                "messages", "id=? AND chat_id=? AND role='assistant'",
                arrayOf(oldId.toString(), chatId.toString())
            )
            val now = System.currentTimeMillis()
            val id = writableDatabase.insert("messages", null, ContentValues().apply {
                put("chat_id", chatId); put("role", "assistant"); put("text", newText)
                put("attachments", "[]"); put("thinking", newThinking); put("created_at", now)
            })
            writableDatabase.update(
                "chats", ContentValues().apply { put("updated_at", now) },
                "id=?", arrayOf(chatId.toString())
            )
            writableDatabase.setTransactionSuccessful()
            return id
        } finally {
            writableDatabase.endTransaction()
        }
    }

    private fun attachmentsToJson(list: List<StoredAttachment>): JSONArray =
        JSONArray().apply {
            list.forEach {
                put(JSONObject().put("name", it.name).put("mime", it.mime ?: "").put("data", it.data ?: ""))
            }
        }

    private fun parseAttachments(json: String): List<StoredAttachment> = runCatching {
        val array = JSONArray(json)
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            StoredAttachment(
                o.optString("name", "Archivo"),
                o.optString("mime", "").ifBlank { null },
                o.optString("data", "").ifBlank { null }
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        @Volatile private var instance: OpenChatDb? = null

        fun get(context: Context): OpenChatDb = instance ?: synchronized(this) {
            instance ?: OpenChatDb(context).also { instance = it }
        }
    }
}
