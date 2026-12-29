package com.wmods.wppenhacer.xposed.core.db

import android.database.sqlite.SQLiteDatabase
import com.wmods.wppenhacer.xposed.utils.YukiLog

/** The row of a chat in WhatsApp's database, which says what message the chat list shows. */
internal object ChatListEntry {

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
            AND EXISTS (SELECT 1 FROM message WHERE _id = ?1 AND message_type <> 7)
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

    private fun update(db: SQLiteDatabase, sql: String, messageRowId: Long, chatRowId: Long) =
        db.compileStatement(sql).use {
            it.bindLong(1, messageRowId)
            it.bindLong(2, chatRowId)
            it.executeUpdateDelete() > 0
        }
}
