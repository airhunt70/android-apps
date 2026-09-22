package com.kimi.reminderapp.domain

object TaskDraftRules {
    fun isValidTitle(title: String): Boolean = title.trim().isNotEmpty()

    fun parseMaxRepeats(input: String): Int? {
        val value = input.trim().toIntOrNull() ?: return null
        return if (value > 0) value else null
    }

    fun isValidMaxRepeats(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return true
        return parseMaxRepeats(trimmed) != null
    }

    fun normalizedNotes(input: String): String? = input.trim().ifEmpty { null }
}
