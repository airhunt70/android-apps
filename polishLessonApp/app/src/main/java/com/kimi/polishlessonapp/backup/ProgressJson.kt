package com.kimi.polishlessonapp.backup

import com.kimi.polishlessonapp.data.local.overlay.LessonNote
import com.kimi.polishlessonapp.data.local.overlay.LessonProgress
import com.kimi.polishlessonapp.data.local.overlay.LessonStatus
import com.kimi.polishlessonapp.json.Json
import com.kimi.polishlessonapp.json.JsonParseException
import com.kimi.polishlessonapp.json.JsonValue
import com.kimi.polishlessonapp.json.JsonWriter
import com.kimi.polishlessonapp.prefs.UserPreferences
import com.kimi.polishlessonapp.reminder.ReminderTime
import com.kimi.polishlessonapp.srs.CardState
import com.kimi.polishlessonapp.srs.Grade
import com.kimi.polishlessonapp.srs.LearningState
import com.kimi.polishlessonapp.srs.ReviewLog
import com.kimi.polishlessonapp.srs.SrsConstants
import java.time.Instant

/** Raised when a progress file cannot be read or is from a newer backup contract. */
class ProgressImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * JSON codec for [ProgressSnapshot]. The file carries a top-level integer `schemaVersion` that is
 * **independent of the Room DB version and the pack `schemaVersion`** (SPEC). Decoding accepts an
 * equal or older `schemaVersion` and **refuses** a newer/unknown one with an actionable message.
 */
object ProgressJson {
    const val SCHEMA_VERSION = 1

    private const val KEY_SCHEMA_VERSION = "schemaVersion"
    private const val KEY_EXPORTED_AT = "exportedAt"
    private const val KEY_CARD_STATES = "cardStates"
    private const val KEY_REVIEW_LOGS = "reviewLogs"
    private const val KEY_LESSON_PROGRESS = "lessonProgress"
    private const val KEY_LESSON_NOTES = "lessonNotes"
    private const val KEY_PREFERENCES = "preferences"

    fun encode(snapshot: ProgressSnapshot, exportedAt: Instant): String {
        val root = linkedMapOf<String, JsonValue>(
            KEY_SCHEMA_VERSION to JsonWriter.num(SCHEMA_VERSION),
            KEY_EXPORTED_AT to JsonWriter.str(exportedAt.toString()),
            KEY_CARD_STATES to JsonWriter.arr(snapshot.cardStates.map(::encodeCardState)),
            KEY_REVIEW_LOGS to JsonWriter.arr(snapshot.reviewLogs.map(::encodeReviewLog)),
            KEY_LESSON_PROGRESS to JsonWriter.arr(snapshot.lessonProgress.map(::encodeProgress)),
            KEY_LESSON_NOTES to JsonWriter.arr(snapshot.lessonNotes.map(::encodeNote)),
            KEY_PREFERENCES to encodePreferences(snapshot.preferences),
        )
        return JsonWriter.write(JsonWriter.obj(root))
    }

    fun decode(text: String): ProgressSnapshot {
        val root = try {
            Json.parse(text)
        } catch (e: JsonParseException) {
            throw ProgressImportException("not a valid progress file: ${e.message}")
        }
        val obj = root as? JsonValue.Obj
            ?: throw ProgressImportException("progress file must be a JSON object")

        val version = (obj[KEY_SCHEMA_VERSION] as? JsonValue.Num)?.toIntExact()
            ?: throw ProgressImportException("progress file is missing an integer schemaVersion")
        if (version > SCHEMA_VERSION) {
            throw ProgressImportException(
                "this progress file uses schemaVersion $version, but this app understands up to " +
                    "$SCHEMA_VERSION — update the app to import it",
            )
        }
        if (version < 1) {
            throw ProgressImportException("unsupported progress schemaVersion $version")
        }

        return ProgressSnapshot(
            cardStates = array(obj, KEY_CARD_STATES).map(::decodeCardState),
            reviewLogs = array(obj, KEY_REVIEW_LOGS).map(::decodeReviewLog),
            lessonProgress = array(obj, KEY_LESSON_PROGRESS).map(::decodeProgress),
            lessonNotes = array(obj, KEY_LESSON_NOTES).map(::decodeNote),
            preferences = decodePreferences(obj[KEY_PREFERENCES]),
            presentPreferenceKeys = preferenceKeys(obj[KEY_PREFERENCES]),
        )
    }

    private fun encodeCardState(state: CardState): JsonValue = JsonWriter.obj(
        linkedMapOf(
            "cardKey" to JsonWriter.str(state.cardKey),
            "state" to JsonWriter.str(state.state.name),
            "priorState" to JsonWriter.strOrNull(state.priorState?.name),
            "orphaned" to JsonWriter.bool(state.orphaned),
            "due" to JsonWriter.num(state.due.toEpochMilli()),
            "intervalDays" to JsonWriter.num(state.intervalDays),
            "ease" to JsonWriter.num(state.ease),
            "stability" to numOrNull(state.stability),
            "difficulty" to numOrNull(state.difficulty),
            "elapsedDays" to JsonWriter.num(state.elapsedDays),
            "scheduledDays" to JsonWriter.num(state.scheduledDays),
            "reps" to JsonWriter.num(state.reps),
            "lapses" to JsonWriter.num(state.lapses),
            "learningStep" to JsonWriter.num(state.learningStep),
            "lastReviewedAt" to instantOrNull(state.lastReviewedAt),
        ),
    )

    private fun decodeCardState(value: JsonValue): CardState {
        val obj = asObject(value, "cardState")
        return CardState(
            cardKey = string(obj, "cardKey"),
            state = enumOf<LearningState>(string(obj, "state")),
            priorState = optionalString(obj, "priorState")?.let { enumOf<LearningState>(it) },
            orphaned = bool(obj, "orphaned"),
            due = instant(obj, "due"),
            intervalDays = double(obj, "intervalDays"),
            ease = double(obj, "ease"),
            stability = optionalDouble(obj, "stability"),
            difficulty = optionalDouble(obj, "difficulty"),
            elapsedDays = int(obj, "elapsedDays"),
            scheduledDays = int(obj, "scheduledDays"),
            reps = int(obj, "reps"),
            lapses = int(obj, "lapses"),
            learningStep = int(obj, "learningStep"),
            lastReviewedAt = optionalInstant(obj, "lastReviewedAt"),
        )
    }

    private fun encodeReviewLog(log: ReviewLog): JsonValue = JsonWriter.obj(
        linkedMapOf(
            "id" to JsonWriter.num(log.id),
            "cardKey" to JsonWriter.str(log.cardKey),
            "grade" to JsonWriter.str(log.grade.name),
            "reviewedAt" to JsonWriter.num(log.reviewedAt.toEpochMilli()),
            "priorIntervalDays" to JsonWriter.num(log.priorIntervalDays),
            "nextIntervalDays" to JsonWriter.num(log.nextIntervalDays),
            "ease" to JsonWriter.num(log.ease),
            "elapsedDays" to JsonWriter.num(log.elapsedDays),
            "scheduledDays" to JsonWriter.num(log.scheduledDays),
            "stability" to numOrNull(log.stability),
            "difficulty" to numOrNull(log.difficulty),
            "isNewCard" to JsonWriter.bool(log.isNewCard),
        ),
    )

    private fun decodeReviewLog(value: JsonValue): ReviewLog {
        val obj = asObject(value, "reviewLog")
        return ReviewLog(
            id = long(obj, "id"),
            cardKey = string(obj, "cardKey"),
            grade = enumOf<Grade>(string(obj, "grade")),
            reviewedAt = instant(obj, "reviewedAt"),
            priorIntervalDays = double(obj, "priorIntervalDays"),
            nextIntervalDays = double(obj, "nextIntervalDays"),
            ease = double(obj, "ease"),
            elapsedDays = int(obj, "elapsedDays"),
            scheduledDays = int(obj, "scheduledDays"),
            stability = optionalDouble(obj, "stability"),
            difficulty = optionalDouble(obj, "difficulty"),
            isNewCard = bool(obj, "isNewCard"),
        )
    }

    private fun encodeProgress(progress: LessonProgress): JsonValue = JsonWriter.obj(
        linkedMapOf(
            "packId" to JsonWriter.str(progress.packId),
            "lessonKey" to JsonWriter.str(progress.lessonKey),
            "status" to JsonWriter.str(progress.status.name),
            "completedAt" to instantOrNull(progress.completedAt),
            "lastViewedAt" to instantOrNull(progress.lastViewedAt),
        ),
    )

    private fun decodeProgress(value: JsonValue): LessonProgress {
        val obj = asObject(value, "lessonProgress")
        return LessonProgress(
            packId = string(obj, "packId"),
            lessonKey = string(obj, "lessonKey"),
            status = enumOf<LessonStatus>(string(obj, "status")),
            completedAt = optionalInstant(obj, "completedAt"),
            lastViewedAt = optionalInstant(obj, "lastViewedAt"),
        )
    }

    private fun encodeNote(note: LessonNote): JsonValue = JsonWriter.obj(
        linkedMapOf(
            "packId" to JsonWriter.str(note.packId),
            "lessonKey" to JsonWriter.str(note.lessonKey),
            "body" to JsonWriter.str(note.body),
            "updatedAt" to JsonWriter.num(note.updatedAt.toEpochMilli()),
        ),
    )

    private fun decodeNote(value: JsonValue): LessonNote {
        val obj = asObject(value, "lessonNote")
        return LessonNote(
            packId = string(obj, "packId"),
            lessonKey = string(obj, "lessonKey"),
            body = string(obj, "body"),
            updatedAt = instant(obj, "updatedAt"),
        )
    }

    private fun encodePreferences(prefs: UserPreferences): JsonValue = JsonWriter.obj(
        linkedMapOf(
            "preferredPolishVoice" to JsonWriter.strOrNull(prefs.preferredPolishVoice),
            "slowRate" to JsonWriter.num(prefs.slowRate.toDouble()),
            "autoPlayAudio" to JsonWriter.bool(prefs.autoPlayAudio),
            "keepScreenOn" to JsonWriter.bool(prefs.keepScreenOn),
            "reduceMotion" to JsonWriter.bool(prefs.reduceMotion),
            "role" to JsonWriter.str(prefs.role),
            "onboardingComplete" to JsonWriter.bool(prefs.onboardingComplete),
            "dailyReminderEnabled" to JsonWriter.bool(prefs.dailyReminderEnabled),
            "reminderTime" to JsonWriter.str(prefs.reminderTime),
            "studySecondsToday" to JsonWriter.num(prefs.studySecondsToday),
            "studySecondsDate" to JsonWriter.strOrNull(prefs.studySecondsDate),
            "newCardsPerDay" to JsonWriter.num(prefs.newCardsPerDay),
            "reviewsPerDay" to JsonWriter.num(prefs.reviewsPerDay),
            "throttleActive" to JsonWriter.bool(prefs.throttleActive),
            "throttleNewCap" to JsonWriter.num(prefs.throttleNewCap),
            "throttleEvaluatedOn" to JsonWriter.strOrNull(prefs.throttleEvaluatedOn),
            "wordsKnownMinIntervalDays" to JsonWriter.num(prefs.wordsKnownMinIntervalDays),
        ),
    )

    private fun decodePreferences(value: JsonValue?): UserPreferences {
        val obj = value as? JsonValue.Obj ?: return UserPreferences()
        return UserPreferences(
            preferredPolishVoice = optionalString(obj, "preferredPolishVoice"),
            slowRate = optionalDouble(obj, "slowRate")?.toFloat() ?: UserPreferences.DEFAULT_SLOW_RATE,
            autoPlayAudio = optionalBool(obj, "autoPlayAudio") ?: false,
            keepScreenOn = optionalBool(obj, "keepScreenOn") ?: true,
            reduceMotion = optionalBool(obj, "reduceMotion") ?: false,
            role = optionalString(obj, "role") ?: UserPreferences.ROLE_LEARNER,
            onboardingComplete = optionalBool(obj, "onboardingComplete") ?: false,
            dailyReminderEnabled = optionalBool(obj, "dailyReminderEnabled") ?: true,
            reminderTime = optionalString(obj, "reminderTime")?.let { ReminderTime.normalize(it) }
                ?: ReminderTime.DEFAULT,
            studySecondsToday = (optionalInt(obj, "studySecondsToday") ?: 0).coerceAtLeast(0),
            studySecondsDate = optionalString(obj, "studySecondsDate"),
            newCardsPerDay = optionalInt(obj, "newCardsPerDay") ?: SrsConstants.NEW_CARDS_PER_DAY,
            reviewsPerDay = optionalInt(obj, "reviewsPerDay") ?: SrsConstants.REVIEWS_PER_DAY,
            throttleActive = optionalBool(obj, "throttleActive") ?: false,
            throttleNewCap = optionalInt(obj, "throttleNewCap") ?: SrsConstants.NEW_CARDS_PER_DAY,
            throttleEvaluatedOn = optionalString(obj, "throttleEvaluatedOn"),
            wordsKnownMinIntervalDays = optionalInt(obj, "wordsKnownMinIntervalDays")
                ?: SrsConstants.WORDS_KNOWN_MIN_INTERVAL_DAYS.toInt(),
        )
    }

    private fun preferenceKeys(value: JsonValue?): Set<String> =
        (value as? JsonValue.Obj)?.fields?.keys?.toSet().orEmpty()

    private fun numOrNull(value: Double?): JsonValue =
        if (value == null) JsonValue.Null else JsonWriter.num(value)

    private fun instantOrNull(value: Instant?): JsonValue =
        if (value == null) JsonValue.Null else JsonWriter.num(value.toEpochMilli())

    private fun array(obj: JsonValue.Obj, key: String): List<JsonValue> {
        val value = obj[key] ?: return emptyList()
        return (value as? JsonValue.Arr)?.items
            ?: throw ProgressImportException("progress file field '$key' must be an array")
    }

    private fun asObject(value: JsonValue, label: String): JsonValue.Obj =
        value as? JsonValue.Obj ?: throw ProgressImportException("progress file $label must be an object")

    private fun string(obj: JsonValue.Obj, key: String): String =
        (obj[key] as? JsonValue.Str)?.value
            ?: throw ProgressImportException("progress file field '$key' must be a string")

    private fun optionalString(obj: JsonValue.Obj, key: String): String? =
        when (val value = obj[key]) {
            null, JsonValue.Null -> null
            is JsonValue.Str -> value.value
            else -> throw ProgressImportException("progress file field '$key' must be a string or null")
        }

    private fun int(obj: JsonValue.Obj, key: String): Int =
        (obj[key] as? JsonValue.Num)?.toIntExact()
            ?: throw ProgressImportException("progress file field '$key' must be an integer")

    private fun long(obj: JsonValue.Obj, key: String): Long =
        (obj[key] as? JsonValue.Num)?.takeIf { it.isIntegral() }?.value?.toLong()
            ?: throw ProgressImportException("progress file field '$key' must be an integer")

    private fun double(obj: JsonValue.Obj, key: String): Double =
        (obj[key] as? JsonValue.Num)?.value
            ?: throw ProgressImportException("progress file field '$key' must be a number")

    private fun optionalDouble(obj: JsonValue.Obj, key: String): Double? =
        when (val value = obj[key]) {
            null, JsonValue.Null -> null
            is JsonValue.Num -> value.value
            else -> throw ProgressImportException("progress file field '$key' must be a number or null")
        }

    private fun optionalInt(obj: JsonValue.Obj, key: String): Int? =
        when (val value = obj[key]) {
            null, JsonValue.Null -> null
            is JsonValue.Num -> value.toIntExact()
            else -> throw ProgressImportException("progress file field '$key' must be an integer or null")
        }

    private fun bool(obj: JsonValue.Obj, key: String): Boolean =
        (obj[key] as? JsonValue.Bool)?.value
            ?: throw ProgressImportException("progress file field '$key' must be a boolean")

    private fun optionalBool(obj: JsonValue.Obj, key: String): Boolean? =
        when (val value = obj[key]) {
            null, JsonValue.Null -> null
            is JsonValue.Bool -> value.value
            else -> throw ProgressImportException("progress file field '$key' must be a boolean or null")
        }

    private fun instant(obj: JsonValue.Obj, key: String): Instant =
        Instant.ofEpochMilli(long(obj, key))

    private fun optionalInstant(obj: JsonValue.Obj, key: String): Instant? =
        when (val value = obj[key]) {
            null, JsonValue.Null -> null
            is JsonValue.Num -> value.takeIf { it.isIntegral() }
                ?.let { Instant.ofEpochMilli(it.value.toLong()) }
                ?: throw ProgressImportException("progress file field '$key' must be an epoch-millis integer")

            else -> throw ProgressImportException("progress file field '$key' must be an epoch-millis integer")
        }

    private inline fun <reified T : Enum<T>> enumOf(name: String): T =
        enumValues<T>().firstOrNull { it.name == name }
            ?: throw ProgressImportException("unknown enum value '$name'")
}
