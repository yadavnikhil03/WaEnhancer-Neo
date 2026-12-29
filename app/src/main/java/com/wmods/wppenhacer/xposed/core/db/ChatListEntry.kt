package com.wmods.wppenhacer.xposed.core.db

import android.database.sqlite.SQLiteDatabase
import com.wmods.wppenhacer.xposed.core.WppCore
import com.wmods.wppenhacer.xposed.utils.Utils
import com.wmods.wppenhacer.xposed.utils.YukiLog
import java.io.File

/**
 * The row of a chat in WhatsApp's database, which says what message the chat list shows. WhatsApp
 * reads it when it starts and can write its old values back until then, so the changes are kept
 * and made again at the next start.
 */
internal object ChatListEntry {

    private const val PREF_PENDING = "restored_last_messages"
    private const val MAX_PENDING = 100

    /** Whether this WhatsApp process still shows the chat list from before a change. */
    @Volatile
    var isOutdated = false
        private set

    // The name of the column with the row of a message, and the one with its position.
    private val POINTERS = listOf(
        "display_message_row_id" to "display_message_sort_id",
        "last_message_row_id" to "last_message_sort_id"
    )

    const val COLUMNS_SQL = "SELECT name FROM pragma_table_info('chat')"

    /**
     * Points the chat to the message, unless it already shows a newer one. System messages, such
     * as "messages are encrypted", are not shown in the chat list.
     */
    fun updateSql(rowColumn: String, sortColumn: String?): String {
        val sort = if (sortColumn == null) "" else
            ", $sortColumn = (SELECT sort_id FROM message WHERE _id = ?1)"
        return """
            UPDATE chat SET $rowColumn = ?1$sort
            WHERE _id = ?2
            AND EXISTS (
                SELECT 1 FROM message WHERE _id = ?1 AND chat_row_id = ?2 AND message_type <> 7
            )
            AND NOT EXISTS (
                SELECT 1 FROM message shown, message restored
                WHERE restored._id = ?1 AND shown.chat_row_id = ?2 AND shown._id <> ?1
                AND shown.sort_id >= restored.sort_id
                AND (shown._id = chat.$rowColumn OR (
                    shown.message_type <> 7 AND NOT EXISTS (
                        SELECT 1 FROM message WHERE _id = chat.$rowColumn AND chat_row_id = ?2
                    )
                ))
            )
        """.trimIndent()
    }

    const val SORT_TIME_SQL =
        "UPDATE chat SET sort_timestamp = MAX(COALESCE(sort_timestamp, 0), " +
            "(SELECT timestamp FROM message WHERE _id = ?1)) WHERE _id = ?2"

    /** Whether the chat list shows the message now. */
    fun showIfNewest(db: SQLiteDatabase, chatRowId: Long, messageRowId: Long): Boolean = try {
        val columns = db.rawQuery(COLUMNS_SQL, null).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        val changed = POINTERS.filter { it.first in columns }.map { (row, sort) ->
            row to update(db, updateSql(row, sort.takeIf { it in columns }), messageRowId, chatRowId)
        }.any { (row, updated) -> updated && row == POINTERS.first().first }
        if (changed && "sort_timestamp" in columns) {
            update(db, SORT_TIME_SQL, messageRowId, chatRowId)
        }
        changed
    } catch (e: Exception) {
        // The message itself is restored, only the chat list shows the previous one.
        YukiLog.log(e)
        false
    }

    /** Call it when [showIfNewest] has changed the chat and the change is saved. */
    @Synchronized
    fun repeatAtNextStart(chatRowId: Long, messageRowId: Long) {
        isOutdated = true
        val pending = decode(WppCore.getPrivString(PREF_PENDING, null)) + (chatRowId to messageRowId)
        WppCore.setPrivString(PREF_PENDING, encode(pending))
    }

    /** Must run before WhatsApp reads its chats. */
    @Synchronized
    fun repeatPending() {
        val pending = decode(WppCore.getPrivString(PREF_PENDING, null))
        if (pending.isEmpty()) return
        // First, so that a problem here can not come back at every start.
        WppCore.setPrivString(PREF_PENDING, null)
        val file = File(Utils.getAccountDataDir(), "/databases/msgstore.db")
        if (!file.exists()) return
        try {
            SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING
            ).use { db -> pending.forEach { (chat, message) -> showIfNewest(db, chat, message) } }
        } catch (e: Exception) {
            YukiLog.log(e)
        }
    }

    fun encode(pending: List<Pair<Long, Long>>) =
        pending.distinct().takeLast(MAX_PENDING).joinToString(",") { "${it.first}:${it.second}" }

    fun decode(value: String?): List<Pair<Long, Long>> = value.orEmpty().split(",").mapNotNull {
        val chat = it.substringBefore(":").toLongOrNull() ?: return@mapNotNull null
        val message = it.substringAfter(":", "").toLongOrNull() ?: return@mapNotNull null
        chat to message
    }

    private fun update(db: SQLiteDatabase, sql: String, messageRowId: Long, chatRowId: Long) =
        db.compileStatement(sql).use {
            it.bindLong(1, messageRowId)
            it.bindLong(2, chatRowId)
            it.executeUpdateDelete() > 0
        }
}
