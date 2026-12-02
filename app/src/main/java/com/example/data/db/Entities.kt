package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.security.KeystoreCryptoManager

enum class LeadStatus(val label: String) {
    PENDING("Pending"),
    SENT("Sent"),
    REPLIED("Replied"),
    OPTED_OUT("Opted-Out"),
    SKIPPED("Skipped");

    companion object {
        fun fromString(raw: String): LeadStatus {
            val normalized = raw.trim().uppercase().replace("-", "_").replace(" ", "_")
            return entries.firstOrNull { it.name == normalized } ?: PENDING
        }
    }
}

@Entity(
    tableName = "districts",
    indices = [Index(value = ["name"], unique = true)]
)
data class DistrictEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val stateOrRegion: String = "Pan-India",
    val sortOrder: Int = 0,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "leads",
    indices = [
        Index(value = ["emailHash"], unique = true),
        Index(value = ["districtName"])
    ]
)
data class LeadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val companyName: String,
    val districtName: String,
    val industry: String,
    val contactRole: String,
    val email: String,
    val emailHash: String = KeystoreCryptoManager.blindIndexEmail(email),
    val website: String = "",
    val sourceUrl: String = "",
    val phone: String = "",
    val status: LeadStatus = LeadStatus.PENDING,
    val subjectVariantUsed: String? = null,
    val lastEmailedAt: Long? = null,
    val lastReplySnippet: String? = null,
    val lastRepliedAt: Long? = null,
    val source: String = "Manual Field Entry",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "outreach_logs")
data class OutreachLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val leadId: Long,
    val companyName: String,
    val email: String,
    val districtName: String,
    val subjectUsed: String,
    val channel: String,
    val result: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "reply_events")
data class ReplyEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val leadEmail: String,
    val leadEmailHash: String = KeystoreCryptoManager.blindIndexEmail(leadEmail),
    val companyName: String,
    val replyText: String,
    val detectedOptOut: Boolean,
    val source: String,
    val timestamp: Long = System.currentTimeMillis()
)
