package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.TypeConverter
import kotlinx.coroutines.flow.Flow

class RoomConverters {
    @TypeConverter
    fun fromLeadStatus(status: LeadStatus): String = status.name

    @TypeConverter
    fun toLeadStatus(value: String): LeadStatus = LeadStatus.fromString(value)
}

@Dao
interface DistrictDao {
    @Query("SELECT * FROM districts ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<DistrictEntity>>

    @Query("SELECT * FROM districts ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllOnce(): List<DistrictEntity>

    @Query("SELECT MAX(sortOrder) FROM districts")
    suspend fun getMaxSortOrder(): Int?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(district: DistrictEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(districts: List<DistrictEntity>): List<Long>

    @Query("UPDATE districts SET isCompleted = :completed WHERE name = :name")
    suspend fun setCompleted(name: String, completed: Boolean)

    @Query("DELETE FROM districts")
    suspend fun deleteAll()
}

@Dao
interface LeadDao {
    @Query("SELECT * FROM leads ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<LeadEntity>>

    @Query("SELECT * FROM leads ORDER BY createdAt DESC, id DESC")
    suspend fun getAllOnce(): List<LeadEntity>

    @Query("SELECT emailHash FROM leads")
    suspend fun getAllEmailHashes(): List<String>

    @Query("SELECT * FROM leads WHERE emailHash = :emailHash LIMIT 1")
    suspend fun findByEmailHash(emailHash: String): LeadEntity?

    @Query("SELECT * FROM leads WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): LeadEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(lead: LeadEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(leads: List<LeadEntity>): List<Long>

    @Query(
        "UPDATE leads SET status = :status, subjectVariantUsed = :variant, lastEmailedAt = :emailedAt WHERE id = :leadId"
    )
    suspend fun markEmailed(
        leadId: Long,
        status: LeadStatus,
        variant: String,
        emailedAt: Long
    )

    @Query(
        "UPDATE leads SET status = :status, lastReplySnippet = :encryptedSnippet, lastRepliedAt = :repliedAt WHERE emailHash = :emailHash"
    )
    suspend fun markReplyByEmailHash(
        emailHash: String,
        status: LeadStatus,
        encryptedSnippet: String,
        repliedAt: Long
    )

    @Query("UPDATE leads SET status = :status WHERE id = :leadId")
    suspend fun updateStatus(leadId: Long, status: LeadStatus)

    @Query("DELETE FROM leads WHERE id = :leadId")
    suspend fun deleteById(leadId: Long)

    @Query("DELETE FROM leads")
    suspend fun deleteAll()
}

@Dao
interface OutreachLogDao {
    @Query("SELECT * FROM outreach_logs ORDER BY timestamp DESC, id DESC LIMIT 200")
    fun observeRecent(): Flow<List<OutreachLogEntity>>

    @Query("SELECT * FROM outreach_logs ORDER BY timestamp DESC, id DESC")
    suspend fun getAllOnce(): List<OutreachLogEntity>

    @Insert
    suspend fun insert(log: OutreachLogEntity): Long

    @Insert
    suspend fun insertAll(logs: List<OutreachLogEntity>)

    @Query("DELETE FROM outreach_logs")
    suspend fun deleteAll()
}

@Dao
interface ReplyEventDao {
    @Query("SELECT * FROM reply_events ORDER BY timestamp DESC, id DESC LIMIT 200")
    fun observeRecent(): Flow<List<ReplyEventEntity>>

    @Query("SELECT * FROM reply_events ORDER BY timestamp DESC, id DESC")
    suspend fun getAllOnce(): List<ReplyEventEntity>

    @Insert
    suspend fun insert(event: ReplyEventEntity): Long

    @Insert
    suspend fun insertAll(events: List<ReplyEventEntity>)

    @Query("DELETE FROM reply_events")
    suspend fun deleteAll()
}
