package com.kimi.englishlessonapp.reader

import com.kimi.englishlessonapp.data.local.content.ContentDao
import com.kimi.englishlessonapp.data.local.content.LessonEntity
import com.kimi.englishlessonapp.data.local.content.PackEntity
import com.kimi.englishlessonapp.lesson.Lesson
import com.kimi.englishlessonapp.lesson.LessonParser
import kotlinx.coroutines.flow.Flow

/**
 * Read-only access to installed lessons. Both listing and full content come from
 * `LessonBodyEntity` (never a re-parsed file or the manifest).
 */
class LessonReaderRepository(private val contentDao: ContentDao) {
    fun observeLessons(): Flow<List<LessonEntity>> = contentDao.observeLessons()

    fun observePacks(): Flow<List<PackEntity>> = contentDao.observePacks()

    suspend fun loadLesson(packId: String, lessonKey: String): Lesson? {
        val body = contentDao.getBody(packId, lessonKey) ?: return null
        return LessonParser.parse(body.body)
    }
}
