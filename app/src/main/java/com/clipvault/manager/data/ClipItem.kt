package com.clipvault.manager.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "clips")
data class ClipItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val category: String = "TEXT",
    val charCount: Int = 0,
    val wordCount: Int = 0
)

enum class ClipCategory {
    ALL, PINNED, LINK, CODE, TEXT, EMAIL, PHONE;

    companion object {
        fun detect(text: String): ClipCategory {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return TEXT
            val lower = trimmed.lowercase()
            if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("www.") || Regex("""https?://\S+""").containsMatchIn(lower)) return LINK
            if (Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""").containsMatchIn(trimmed)) return EMAIL
            if (Regex("""^\+?[\d\s\-()]{7,}$""").matches(trimmed) && trimmed.any { it.isDigit() }) return PHONE
            if (trimmed.contains("{") && trimmed.contains("}") ||
                trimmed.contains("function") || trimmed.contains("class ") ||
                trimmed.contains("import ") || trimmed.contains("=>") ||
                trimmed.contains(";") && trimmed.contains("\n") ||
                trimmed.lines().size > 3 && trimmed.contains("=") ||
                trimmed.startsWith("<") && trimmed.endsWith(">") ||
                trimmed.contains("```")
            ) return CODE
            return TEXT
        }
    }
}

enum class AutoDeleteOption(val label: String, val millis: Long?) {
    NEVER("Never", null),
    ONE_HOUR("1 hour", 60 * 60 * 1000L),
    ONE_DAY("24 hours", 24 * 60 * 60 * 1000L),
    THREE_DAYS("3 days", 3 * 24 * 60 * 60 * 1000L),
    SEVEN_DAYS("7 days", 7 * 24 * 60 * 60 * 1000L),
    THIRTY_DAYS("30 days", 30 * 24 * 60 * 60 * 1000L)
}
