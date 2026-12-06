package com.kimi.englishlessonapp.lesson

import com.kimi.englishlessonapp.support.LessonFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LessonParserTest {
    private val valid = LessonFixture.json("lsn1", 1)

    @Test
    fun parsesAValidLesson() {
        val lesson = LessonParser.parse(valid)
        assertEquals("lsn1", lesson.lessonKey)
        assertEquals(1, lesson.number)
        assertEquals(Level.A1_PLUS, lesson.level)
        assertEquals(3, lesson.block)
        assertEquals(5, lesson.newWords.size)
        assertEquals(5, lesson.story.sentences.size)
        assertEquals(3, lesson.circle.size)
        assertEquals(4, lesson.talk.size)
        assertEquals(6, lesson.practice.size)
        assertEquals(4, lesson.speak.size)
    }

    @Test
    fun defaultsTeacherNotesToEmptyAndCueToNullWhenAbsent() {
        val lesson = LessonParser.parse(valid)
        assertEquals(emptyList<String>(), lesson.teacher.notes)
        assertNull(lesson.warmUp.first().cue)
    }

    @Test
    fun parsesTeacherNotesAndWarmUpCueWhenPresent() {
        val withExtras = valid
            .replace("\"errorNote\": \"e\"", "\"errorNote\": \"e\", \"notes\": [\"n1\", \"n2\"]")
            .replace("{ \"pl\": \"Warm.\" }", "{ \"pl\": \"Warm.\", \"cue\": \"teacher aside\" }")
        val lesson = LessonParser.parse(withExtras)
        assertEquals(listOf("n1", "n2"), lesson.teacher.notes)
        assertEquals("teacher aside", lesson.warmUp.first().cue)
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsUnknownRootProperty() {
        LessonParser.parse(valid.replaceFirst("{", "{\"bogus\":1,"))
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsTooFewNewWords() {
        LessonParser.parse(
            valid.replace(
                Regex(",\\s*\\{ \"lemma\": \"epsilon\", \"gloss\": \"epsilon\" \\}"),
                "",
            ),
        )
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsOutOfRangeTime() {
        LessonParser.parse(valid.replace("\"timeMinutes\": 15", "\"timeMinutes\": 10"))
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsOutOfRangeBlock() {
        LessonParser.parse(valid.replace("\"block\": 3", "\"block\": 9"))
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsOpenItemWithAStringAnswer() {
        LessonParser.parse(
            valid.replace(
                "{ \"type\": \"gap\", \"prompt\": \"p1\", \"answer\": \"a1\", \"open\": false }",
                "{ \"type\": \"open\", \"prompt\": \"p1\", \"answer\": \"a1\", \"open\": true }",
            ),
        )
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsClosedItemWithNullAnswer() {
        LessonParser.parse(
            valid.replace(
                "{ \"type\": \"gap\", \"prompt\": \"p1\", \"answer\": \"a1\", \"open\": false }",
                "{ \"type\": \"gap\", \"prompt\": \"p1\", \"answer\": null, \"open\": false }",
            ),
        )
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsMissingRequiredField() {
        LessonParser.parse(valid.replace("\"title\": \"Test lsn1\",", ""))
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsUnknownNestedProperty() {
        LessonParser.parse(valid.replace("\"scene\": \"s\",", "\"scene\": \"s\", \"nope\": 1,"))
    }

    @Test
    fun parsesSpeakLinesAndTheirOptionalModel() {
        val withModel = valid.replace(
            "{ \"text\": \"s1\" }",
            "{ \"text\": \"s1 ___\", \"model\": \"s1 filled\" }",
        )
        val lesson = LessonParser.parse(withModel)
        assertEquals(SpeakLine("s1 ___", "s1 filled"), lesson.speak.first())
        assertNull(lesson.speak[1].model)
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsASpeakItemThatIsNotAnObject() {
        LessonParser.parse(valid.replace("{ \"text\": \"s1\" }", "\"s1\""))
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsUnknownSpeakProperty() {
        LessonParser.parse(valid.replace("{ \"text\": \"s3\" }", "{ \"text\": \"s3\", \"bogus\": 1 }"))
    }

    @Test
    fun parsesAChooseItemWithOptions() {
        val withChoose = valid.replace(
            "{ \"type\": \"gap\", \"prompt\": \"p1\", \"answer\": \"a1\", \"open\": false }",
            "{ \"type\": \"choose\", \"prompt\": \"p1\", \"options\": [\"a\", \"b\"], " +
                "\"answer\": \"a\", \"open\": false }",
        )
        val lesson = LessonParser.parse(withChoose)
        assertEquals(listOf("a", "b"), lesson.practice.first().options)
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsAChooseItemWithoutOptions() {
        LessonParser.parse(
            valid.replace(
                "{ \"type\": \"gap\", \"prompt\": \"p1\", \"answer\": \"a1\", \"open\": false }",
                "{ \"type\": \"choose\", \"prompt\": \"p1\", \"answer\": \"a1\", \"open\": false }",
            ),
        )
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsAGapWhoseAnswerCountDoesNotMatchItsBlanks() {
        LessonParser.parse(
            valid.replace(
                "{ \"type\": \"gap\", \"prompt\": \"p1\", \"answer\": \"a1\", \"open\": false }",
                "{ \"type\": \"gap\", \"prompt\": \"___ i ___\", \"answer\": \"a1\", \"open\": false }",
            ),
        )
    }

    @Test(expected = LessonValidationException::class)
    fun rejectsOptionsOnAGapItem() {
        LessonParser.parse(
            valid.replace(
                "{ \"type\": \"gap\", \"prompt\": \"p1\", \"answer\": \"a1\", \"open\": false }",
                "{ \"type\": \"gap\", \"prompt\": \"p1\", \"options\": [\"x\"], " +
                    "\"answer\": \"a1\", \"open\": false }",
            ),
        )
    }
}
