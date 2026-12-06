package com.kimi.englishlessonapp.lesson

import com.kimi.englishlessonapp.content.CardType
import com.kimi.englishlessonapp.json.Json
import com.kimi.englishlessonapp.json.JsonParseException
import com.kimi.englishlessonapp.json.JsonValue

class LessonValidationException(val errors: List<String>) :
    Exception(errors.joinToString(separator = "; "))

/**
 * Strict parser + validator for the lesson JSON contract (SPEC "Lesson JSON schema").
 *
 * Enforces `additionalProperties: false`, required keys, types, enum tokens, hard bounds, and the
 * open-ended practice invariants. On any error it throws [LessonValidationException] carrying every
 * problem found, so a pack is rejected as a whole (never partially imported).
 */
object LessonParser {
    private val LESSON_KEY_PATTERN = Regex("^lsn[0-9]+$")
    private val ROOT_KEYS = setOf(
        "schemaVersion", "lessonKey", "number", "title", "titleEn", "level", "block", "cefrBlock",
        "timeMinutes", "grammarJob", "newWords", "recycle", "teacher", "warmUp", "story", "circle",
        "talk", "gloss", "grammar", "practice", "speak", "close", "cards",
    )
    private val GRAMMAR_JOB_KEYS = setOf("id", "pattern", "name", "case")
    private val NEW_WORD_KEYS = setOf("lemma", "gloss", "surface", "pos", "gender", "freqRank", "review")
    private val PRONUNCIATION_KEYS = setOf("word", "respelling")
    private val TEACHER_KEYS = setOf("scene", "doNot", "pronunciation", "errorNote", "notes")
    private val WARM_UP_KEYS = setOf("pl", "gloss", "cue")
    private val STORY_KEYS = setOf("sentences")
    private val STORY_SENTENCE_KEYS = setOf("pl", "en", "pattern", "speakable")
    private val SPEAKABLE_KEYS = setOf("speak")
    private val CIRCLE_KEYS = setOf("pl", "answer", "gloss")
    private val TALK_KEYS = setOf("speaker", "pl", "en", "speakable")
    private val GRAMMAR_KEYS = setOf("meaning", "form", "enToPl", "examples")
    private val GRAMMAR_EXAMPLE_KEYS = setOf("pl", "gloss", "speakable")
    private val PRACTICE_KEYS = setOf("type", "prompt", "options", "answer", "open")
    private val SPEAK_LINE_KEYS = setOf("text", "model", "gloss")
    private val CLOSE_KEYS = setOf("ruleEn", "homework")
    private val CARD_KEYS = setOf("type", "prompt", "answer", "audioText", "sourceId")
    private val CARD_SOURCE_ID_PATTERN = Regex("^[a-z0-9._-]+$")

    fun parse(text: String): Lesson {
        val root = try {
            Json.parse(text)
        } catch (e: JsonParseException) {
            throw LessonValidationException(listOf("invalid JSON: ${e.message}"))
        }
        return parse(root)
    }

    fun parse(root: JsonValue): Lesson {
        val validator = Validator()
        val lesson = validator.lesson(root)
        if (validator.errors.isNotEmpty()) {
            throw LessonValidationException(validator.errors)
        }
        return lesson
    }

    private class Validator {
        val errors = mutableListOf<String>()

        private fun fail(path: String, message: String) {
            errors += "$path: $message"
        }

        fun lesson(root: JsonValue): Lesson {
            val obj = asObject(root, "$") ?: return dummyLesson()
            rejectUnknown(obj, ROOT_KEYS, "$")

            val schemaVersion = requiredInt(obj, "schemaVersion", "$")
            if (schemaVersion != 1) fail("$.schemaVersion", "must be exactly 1")

            val lessonKey = requiredString(obj, "lessonKey", "$")
            if (!LESSON_KEY_PATTERN.matches(lessonKey)) {
                fail("$.lessonKey", "must match ^lsn[0-9]+$, got '$lessonKey'")
            }

            val number = requiredInt(obj, "number", "$")
            if (number < 1) fail("$.number", "must be >= 1")

            val title = requiredString(obj, "title", "$")

            val levelToken = requiredString(obj, "level", "$")
            val level = Level.fromToken(levelToken)
            if (level == null) fail("$.level", "unknown level '$levelToken'")

            val block = requiredInt(obj, "block", "$")
            if (block !in 1..8) fail("$.block", "must be 1..8, got $block")

            val timeMinutes = optionalInt(obj, "timeMinutes", "$")
            if (timeMinutes != null && timeMinutes !in 15..30) {
                fail("$.timeMinutes", "must be 15..30, got $timeMinutes")
            }

            val grammarJob = grammarJob(obj["grammarJob"], "$.grammarJob")
            val newWords = newWords(obj["newWords"], "$.newWords")
            val recycle = requiredStringList(obj, "recycle", "$")
            val teacher = teacher(obj["teacher"], "$.teacher")
            val warmUp = warmUp(obj["warmUp"], "$.warmUp")
            val story = story(obj["story"], "$.story")
            val circle = circle(obj["circle"], "$.circle")
            val talk = talk(obj["talk"], "$.talk")
            val gloss = optionalString(obj, "gloss", "$")
            val grammar = grammar(obj["grammar"], "$.grammar")
            val practice = practice(obj["practice"], "$.practice")
            val speak = speak(obj["speak"], "$.speak")
            val close = close(obj["close"], "$.close")
            val cards = cards(obj["cards"], "$.cards")

            return Lesson(
                schemaVersion = schemaVersion,
                lessonKey = lessonKey,
                number = number,
                title = title,
                titleEn = optionalString(obj, "titleEn", "$"),
                level = level ?: Level.A0,
                block = block,
                cefrBlock = optionalString(obj, "cefrBlock", "$"),
                timeMinutes = timeMinutes,
                grammarJob = grammarJob,
                newWords = newWords,
                recycle = recycle,
                teacher = teacher,
                warmUp = warmUp,
                story = story,
                circle = circle,
                talk = talk,
                gloss = gloss,
                grammar = grammar,
                practice = practice,
                speak = speak,
                close = close,
                cards = cards,
            )
        }

        private fun grammarJob(value: JsonValue?, path: String): GrammarJob {
            val obj = asObject(value, path) ?: return GrammarJob("", "", "", null)
            rejectUnknown(obj, GRAMMAR_JOB_KEYS, path)
            val id = requiredString(obj, "id", path)
            val pattern = requiredString(obj, "pattern", path)
            val name = requiredString(obj, "name", path)
            var case: GrammaticalCase? = null
            val caseValue = obj["case"]
            if (caseValue != null && caseValue !is JsonValue.Null) {
                val token = asString(caseValue, "$path.case")
                if (token == null) {
                    fail("$path.case", "must be a string case token or null")
                } else {
                    case = GrammaticalCase.entries.firstOrNull { it.name == token }
                    if (case == null) fail("$path.case", "unknown case '$token'")
                }
            }
            return GrammarJob(id, pattern, name, case)
        }

        private fun newWords(value: JsonValue?, path: String): List<NewWord> {
            val arr = asArray(value, path) ?: return emptyList()
            if (arr.size !in 5..8) fail(path, "must have 5..8 items, got ${arr.size}")
            return arr.mapIndexed { index, item ->
                val itemPath = "$path[$index]"
                val obj = asObject(item, itemPath) ?: return@mapIndexed dummyNewWord()
                rejectUnknown(obj, NEW_WORD_KEYS, itemPath)
                val lemma = requiredString(obj, "lemma", itemPath)
                val gloss = requiredString(obj, "gloss", itemPath)
                val gender = optionalString(obj, "gender", itemPath)
                if (gender != null && gender !in setOf("m", "f", "n")) {
                    fail("$itemPath.gender", "must be one of m|f|n, got '$gender'")
                }
                val freqRank = optionalInt(obj, "freqRank", itemPath)
                if (freqRank != null && freqRank < 0) fail("$itemPath.freqRank", "must be >= 0")
                NewWord(
                    lemma = lemma,
                    gloss = gloss,
                    surface = optionalString(obj, "surface", itemPath),
                    pos = optionalString(obj, "pos", itemPath),
                    gender = gender,
                    freqRank = freqRank,
                    review = optionalBool(obj, "review", itemPath) ?: false,
                )
            }
        }

        private fun teacher(value: JsonValue?, path: String): Teacher {
            val obj = asObject(value, path) ?: return dummyTeacher()
            rejectUnknown(obj, TEACHER_KEYS, path)
            val scene = requiredString(obj, "scene", path)
            val doNot = strList(obj["doNot"], "$path.doNot", required = false)
            val pronunciation = pronunciation(obj["pronunciation"], "$path.pronunciation")
            val errorNote = requiredString(obj, "errorNote", path)
            val notes = strList(obj["notes"], "$path.notes", required = false)
            return Teacher(scene, doNot, pronunciation, errorNote, notes)
        }

        private fun pronunciation(value: JsonValue?, path: String): List<Pronunciation> {
            val arr = asArray(value, path) ?: return emptyList()
            if (arr.size !in 1..2) fail(path, "must have 1..2 items, got ${arr.size}")
            return arr.mapIndexed { index, item ->
                val itemPath = "$path[$index]"
                val obj = asObject(item, itemPath) ?: return@mapIndexed Pronunciation("", "")
                rejectUnknown(obj, PRONUNCIATION_KEYS, itemPath)
                Pronunciation(
                    word = requiredString(obj, "word", itemPath),
                    respelling = requiredString(obj, "respelling", itemPath),
                )
            }
        }

        private fun warmUp(value: JsonValue?, path: String): List<WarmUp> {
            val arr = asArray(value, path) ?: return emptyList()
            return arr.mapIndexed { index, item ->
                val itemPath = "$path[$index]"
                val obj = asObject(item, itemPath) ?: return@mapIndexed WarmUp("", null, null)
                rejectUnknown(obj, WARM_UP_KEYS, itemPath)
                WarmUp(
                    pl = requiredString(obj, "pl", itemPath),
                    gloss = optionalString(obj, "gloss", itemPath),
                    cue = optionalString(obj, "cue", itemPath),
                )
            }
        }

        private fun story(value: JsonValue?, path: String): Story {
            val obj = asObject(value, path) ?: return Story(emptyList())
            rejectUnknown(obj, STORY_KEYS, path)
            val sentences = asArray(obj["sentences"], "$path.sentences")
            if (sentences == null) {
                fail("$path.sentences", "is required")
                return Story(emptyList())
            }
            if (sentences.size !in 5..13) {
                fail("$path.sentences", "must have 5..13 items, got ${sentences.size}")
            }
            return Story(sentences.mapIndexed { index, item -> storySentence(item, "$path.sentences[$index]") })
        }

        private fun storySentence(value: JsonValue?, path: String): StorySentence {
            val obj = asObject(value, path) ?: return StorySentence("", null, false, null)
            rejectUnknown(obj, STORY_SENTENCE_KEYS, path)
            return StorySentence(
                pl = requiredString(obj, "pl", path),
                en = optionalString(obj, "en", path),
                pattern = optionalBool(obj, "pattern", path) ?: false,
                speakable = speakable(obj["speakable"], "$path.speakable"),
            )
        }

        private fun speakable(value: JsonValue?, path: String): Speakable? {
            if (value == null) return null
            val obj = asObject(value, path) ?: return null
            rejectUnknown(obj, SPEAKABLE_KEYS, path)
            val speak = strList(obj["speak"], "$path.speak", required = true)
            if (speak.isEmpty()) fail("$path.speak", "must not be empty")
            return Speakable(speak)
        }

        private fun circle(value: JsonValue?, path: String): List<CircleItem> {
            val arr = asArray(value, path) ?: return emptyList()
            if (arr.size != 3) fail(path, "must have exactly 3 items, got ${arr.size}")
            return arr.mapIndexed { index, item ->
                val itemPath = "$path[$index]"
                val obj = asObject(item, itemPath) ?: return@mapIndexed CircleItem("", false, null)
                rejectUnknown(obj, CIRCLE_KEYS, itemPath)
                CircleItem(
                    pl = requiredString(obj, "pl", itemPath),
                    answer = requiredBool(obj, "answer", itemPath),
                    gloss = optionalString(obj, "gloss", itemPath),
                )
            }
        }

        private fun talk(value: JsonValue?, path: String): List<TalkLine> {
            val arr = asArray(value, path) ?: return emptyList()
            if (arr.size !in 4..8) fail(path, "must have 4..8 items, got ${arr.size}")
            return arr.mapIndexed { index, item ->
                val itemPath = "$path[$index]"
                val obj = asObject(item, itemPath) ?: return@mapIndexed TalkLine("", "", null, null)
                rejectUnknown(obj, TALK_KEYS, itemPath)
                val token = requiredString(obj, "speaker", itemPath)
                if (token.isBlank()) fail("$itemPath.speaker", "speaker must not be blank")
                TalkLine(
                    speaker = token,
                    pl = requiredString(obj, "pl", itemPath),
                    en = optionalString(obj, "en", itemPath),
                    speakable = speakable(obj["speakable"], "$itemPath.speakable"),
                )
            }
        }

        private fun grammar(value: JsonValue?, path: String): Grammar {
            val obj = asObject(value, path) ?: return dummyGrammar()
            rejectUnknown(obj, GRAMMAR_KEYS, path)
            val examples = asArray(obj["examples"], "$path.examples")
            if (examples == null) {
                fail("$path.examples", "is required")
            } else if (examples.size < 3) {
                fail("$path.examples", "must have at least 3 items, got ${examples.size}")
            }
            return Grammar(
                meaning = requiredString(obj, "meaning", path),
                form = strList(obj["form"], "$path.form", required = true),
                enToPl = requiredString(obj, "enToPl", path),
                examples = examples?.mapIndexed { index, item ->
                    grammarExample(item, "$path.examples[$index]")
                } ?: emptyList(),
            )
        }

        private fun grammarExample(value: JsonValue?, path: String): GrammarExample {
            val obj = asObject(value, path) ?: return GrammarExample("", null, null)
            rejectUnknown(obj, GRAMMAR_EXAMPLE_KEYS, path)
            return GrammarExample(
                pl = requiredString(obj, "pl", path),
                gloss = optionalString(obj, "gloss", path),
                speakable = speakable(obj["speakable"], "$path.speakable"),
            )
        }

        private fun practice(value: JsonValue?, path: String): List<PracticeItem> {
            val arr = asArray(value, path) ?: return emptyList()
            if (arr.size !in 6..10) fail(path, "must have 6..10 items, got ${arr.size}")
            return arr.mapIndexed { index, item -> practiceItem(item, "$path[$index]") }
        }

        private fun practiceItem(value: JsonValue?, path: String): PracticeItem {
            val obj = asObject(value, path) ?: return PracticeItem(PracticeType.GAP, "", null, "", false)
            rejectUnknown(obj, PRACTICE_KEYS, path)
            val typeToken = requiredString(obj, "type", path)
            val type = PracticeType.fromToken(typeToken)
            if (type == null) fail("$path.type", "unknown type '$typeToken'")
            val prompt = requiredString(obj, "prompt", path)
            val open = requiredBool(obj, "open", path)
            val answerValue = obj["answer"] ?: JsonValue.Null.also { fail("$path.answer", "is required") }
            val answer = when (answerValue) {
                is JsonValue.Str -> answerValue.value
                JsonValue.Null -> null
                else -> {
                    fail("$path.answer", "must be a string or null")
                    null
                }
            }
            val options = obj["options"]?.let { strList(it, "$path.options", required = false) }

            val requiresOptions = type == PracticeType.CHOOSE || type == PracticeType.ORDER
            if (requiresOptions && options == null) {
                fail("$path.options", "is required for type=$typeToken")
            } else if (!requiresOptions && options != null) {
                fail("$path.options", "is only allowed for type=choose|order")
            }

            if (open) {
                if (type != PracticeType.OPEN) fail(path, "open=true requires type=open")
                if (answer != null) fail(path, "open=true requires answer=null")
            } else {
                if (type == PracticeType.OPEN) fail(path, "type=open requires open=true")
                if (answer == null) fail(path, "open=false requires a string answer")
            }

            if (type == PracticeType.GAP && !open && answer != null && prompt.contains("___")) {
                val blanks = prompt.split("___").size - 1
                val parts = if (answer.contains(" / ")) {
                    answer.split(" / ").filter { it.isNotBlank() }
                } else {
                    listOf(answer)
                }
                if (blanks != parts.size) {
                    fail("$path.answer", "gap has $blanks blank(s) but ${parts.size} answer part(s)")
                }
            }

            return PracticeItem(
                type = type ?: PracticeType.GAP,
                prompt = prompt,
                options = options,
                answer = answer,
                open = open,
            )
        }

        private fun speak(value: JsonValue?, path: String): List<SpeakLine> {
            val arr = asArray(value, path) ?: return emptyList()
            if (arr.size !in 4..6) fail(path, "must have 4..6 items, got ${arr.size}")
            return arr.mapIndexed { index, item ->
                val itemPath = "$path[$index]"
                val obj = asObject(item, itemPath) ?: return@mapIndexed SpeakLine("", null, null)
                rejectUnknown(obj, SPEAK_LINE_KEYS, itemPath)
                SpeakLine(
                    text = requiredString(obj, "text", itemPath),
                    model = optionalString(obj, "model", itemPath),
                    gloss = optionalString(obj, "gloss", itemPath),
                )
            }
        }

        private fun close(value: JsonValue?, path: String): Close {
            val obj = asObject(value, path) ?: return Close("", "")
            rejectUnknown(obj, CLOSE_KEYS, path)
            return Close(
                ruleEn = requiredString(obj, "ruleEn", path),
                homework = requiredString(obj, "homework", path),
            )
        }

        private fun cards(value: JsonValue?, path: String): List<AuthoredCard> {
            if (value == null) return emptyList()
            val arr = asArray(value, path) ?: return emptyList()
            return arr.mapIndexed { index, item ->
                val itemPath = "$path[$index]"
                val obj = asObject(item, itemPath) ?: return@mapIndexed AuthoredCard(CardType.RECOGNITION, "", "", null, null)
                rejectUnknown(obj, CARD_KEYS, itemPath)
                val token = requiredString(obj, "type", itemPath)
                val type = CardType.fromKey(token)
                if (type == null) fail("$itemPath.type", "unknown card type '$token'")
                val sourceId = optionalString(obj, "sourceId", itemPath)
                if (sourceId != null && !CARD_SOURCE_ID_PATTERN.matches(sourceId)) {
                    fail("$itemPath.sourceId", "must match ^[a-z0-9._-]+$")
                }
                AuthoredCard(
                    type = type ?: CardType.RECOGNITION,
                    prompt = requiredString(obj, "prompt", itemPath),
                    answer = requiredString(obj, "answer", itemPath),
                    audioText = optionalString(obj, "audioText", itemPath),
                    sourceId = sourceId,
                )
            }
        }

        // --- primitive helpers -------------------------------------------------

        private fun asObject(value: JsonValue?, path: String): JsonValue.Obj? {
            if (value == null) {
                fail(path, "is required")
                return null
            }
            return value as? JsonValue.Obj ?: run {
                fail(path, "must be an object")
                null
            }
        }

        private fun asArray(value: JsonValue?, path: String): List<JsonValue>? {
            if (value == null) {
                fail(path, "is required")
                return null
            }
            return (value as? JsonValue.Arr)?.items ?: run {
                fail(path, "must be an array")
                null
            }
        }

        private fun asString(value: JsonValue, path: String): String? =
            (value as? JsonValue.Str)?.value ?: run {
                fail(path, "must be a string")
                null
            }

        private fun rejectUnknown(obj: JsonValue.Obj, allowed: Set<String>, path: String) {
            for (key in obj.fields.keys) {
                if (key !in allowed) fail(path, "unknown property '$key'")
            }
        }

        private fun requiredString(obj: JsonValue.Obj, key: String, path: String): String {
            val value = obj[key]
            if (value == null) {
                fail("$path.$key", "is required")
                return ""
            }
            return asString(value, "$path.$key") ?: ""
        }

        private fun optionalString(obj: JsonValue.Obj, key: String, path: String): String? {
            val value = obj[key] ?: return null
            if (value is JsonValue.Null) return null
            return asString(value, "$path.$key")
        }

        private fun requiredInt(obj: JsonValue.Obj, key: String, path: String): Int {
            val value = obj[key]
            if (value == null) {
                fail("$path.$key", "is required")
                return 0
            }
            return intValue(value, "$path.$key") ?: 0
        }

        private fun optionalInt(obj: JsonValue.Obj, key: String, path: String): Int? {
            val value = obj[key] ?: return null
            if (value is JsonValue.Null) return null
            return intValue(value, "$path.$key")
        }

        private fun intValue(value: JsonValue, path: String): Int? {
            val num = value as? JsonValue.Num ?: run {
                fail(path, "must be an integer")
                return null
            }
            return num.toIntExact() ?: run {
                fail(path, "must be an integer")
                null
            }
        }

        private fun requiredBool(obj: JsonValue.Obj, key: String, path: String): Boolean {
            val value = obj[key]
            if (value == null) {
                fail("$path.$key", "is required")
                return false
            }
            return (value as? JsonValue.Bool)?.value ?: run {
                fail("$path.$key", "must be a boolean")
                false
            }
        }

        private fun optionalBool(obj: JsonValue.Obj, key: String, path: String): Boolean? {
            val value = obj[key] ?: return null
            if (value is JsonValue.Null) return null
            return (value as? JsonValue.Bool)?.value ?: run {
                fail("$path.$key", "must be a boolean")
                null
            }
        }

        private fun strList(value: JsonValue?, path: String, required: Boolean): List<String> {
            if (value == null) {
                if (required) fail(path, "is required")
                return emptyList()
            }
            val arr = value as? JsonValue.Arr ?: run {
                fail(path, "must be an array")
                return emptyList()
            }
            return arr.items.mapIndexed { index, item ->
                (item as? JsonValue.Str)?.value ?: run {
                    fail("$path[$index]", "must be a string")
                    ""
                }
            }
        }

        private fun requiredStringList(obj: JsonValue.Obj, key: String, path: String): List<String> =
            strList(obj[key], "$path.$key", required = true)

        // --- placeholders (never surface: a non-empty error list is thrown) -----

        private fun dummyNewWord() = NewWord("", "", null, null, null, null)

        private fun dummyTeacher() = Teacher("", emptyList(), emptyList(), "", emptyList())

        private fun dummyGrammar() = Grammar("", emptyList(), "", emptyList())

        private fun dummyLesson() = Lesson(
            schemaVersion = 0,
            lessonKey = "",
            number = 0,
            title = "",
            titleEn = null,
            level = Level.A0,
            block = 0,
            cefrBlock = null,
            timeMinutes = null,
            grammarJob = GrammarJob("", "", "", null),
            newWords = emptyList(),
            recycle = emptyList(),
            teacher = dummyTeacher(),
            warmUp = emptyList(),
            story = Story(emptyList()),
            circle = emptyList(),
            talk = emptyList(),
            gloss = null,
            grammar = dummyGrammar(),
            practice = emptyList(),
            speak = emptyList(),
            close = Close("", ""),
            cards = emptyList(),
        )
    }
}
