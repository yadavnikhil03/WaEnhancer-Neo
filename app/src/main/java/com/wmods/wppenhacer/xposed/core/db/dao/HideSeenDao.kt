package com.wmods.wppenhacer.xposed.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.wmods.wppenhacer.xposed.core.db.entity.HideSeenEntity

@Dao
interface HideSeenDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertOrIgnore(entity: HideSeenEntity): Long

    @Query("UPDATE hide_seen_messages SET read = :viewed WHERE (jid IN (:jids) OR userjid IN (:jids)) AND message_id = :messageId")
    fun updateRead(jids: List<String>, messageId: String, viewed: Int): Int

    @Query("UPDATE hide_seen_messages SET played = :viewed WHERE (jid IN (:jids) OR userjid IN (:jids)) AND message_id = :messageId")
    fun updatePlayed(jids: List<String>, messageId: String, viewed: Int): Int

    @Query("UPDATE hide_seen_messages SET read = :viewed WHERE (jid IN (:jids) OR userjid IN (:jids)) AND message_id IN (:messageIds)")
    fun updateReadBatch(jids: List<String>, messageIds: List<String>, viewed: Int): Int

    @Query("UPDATE hide_seen_messages SET played = :viewed WHERE (jid IN (:jids) OR userjid IN (:jids)) AND message_id IN (:messageIds)")
    fun updatePlayedBatch(jids: List<String>, messageIds: List<String>, viewed: Int): Int

    @Query("SELECT read FROM hide_seen_messages WHERE (jid IN (:jids) OR userjid IN (:jids)) AND message_id = :messageId")
    fun getReadState(jids: List<String>, messageId: String): Int?

    @Query("SELECT played FROM hide_seen_messages WHERE (jid IN (:jids) OR userjid IN (:jids)) AND message_id = :messageId")
    fun getPlayedState(jids: List<String>, messageId: String): Int?

    @Query("SELECT _id, jid, userjid, message_id, read, played FROM hide_seen_messages WHERE (jid IN (:jids) OR userjid IN (:jids)) AND read = :viewed AND _id > :afterId ORDER BY _id ASC LIMIT :limit")
    fun getMessagesByReadState(jids: List<String>, viewed: Int, afterId: Long, limit: Int): List<HideSeenEntity>

    @Query("SELECT _id, jid, userjid, message_id, read, played FROM hide_seen_messages WHERE (jid IN (:jids) OR userjid IN (:jids)) AND played = :viewed AND _id > :afterId ORDER BY _id ASC LIMIT :limit")
    fun getMessagesByPlayedState(jids: List<String>, viewed: Int, afterId: Long, limit: Int): List<HideSeenEntity>

    @Query("SELECT jid FROM hide_seen_messages GROUP BY jid HAVING COUNT(*) > :keep")
    fun getJidsWithMoreThan(keep: Int): List<String>

    /** Keeps the newest [keep] rows of a chat. */
    @Query("DELETE FROM hide_seen_messages WHERE jid = :jid AND _id <= (SELECT _id FROM hide_seen_messages WHERE jid = :jid ORDER BY _id DESC LIMIT 1 OFFSET :keep)")
    fun deleteOldest(jid: String, keep: Int): Int

    @Query("UPDATE hide_seen_messages SET userjid = :userJid WHERE jid = :jid AND message_id = :messageId AND userjid IS NULL")
    fun updateUserJidIfNeeded(jid: String, userJid: String, messageId: String): Int
}
