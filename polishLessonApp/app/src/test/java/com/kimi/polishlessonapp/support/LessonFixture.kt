package com.kimi.polishlessonapp.support

/**
 * A minimal but schema-valid lesson JSON template. `{{KEY}}`, `{{NUM}}`, `{{BLOCK}}` and `{{LEVEL}}`
 * are substituted. Content is deliberately simple; it exists to exercise the parser and deriver.
 */
object LessonFixture {
    fun json(
        lessonKey: String,
        number: Int,
        block: Int = 3,
        level: String = "A1+",
    ): String = TEMPLATE
        .replace("{{KEY}}", lessonKey)
        .replace("{{NUM}}", number.toString())
        .replace("{{BLOCK}}", block.toString())
        .replace("{{LEVEL}}", level)

    private val TEMPLATE = """
        {
          "schemaVersion": 1,
          "lessonKey": "{{KEY}}",
          "number": {{NUM}},
          "title": "Test {{KEY}}",
          "level": "{{LEVEL}}",
          "block": {{BLOCK}},
          "timeMinutes": 15,
          "grammarJob": { "id": "g", "pattern": "p", "name": "n", "case": null },
          "newWords": [
            { "lemma": "alfa", "gloss": "alpha" },
            { "lemma": "beta", "gloss": "beta" },
            { "lemma": "gamma", "gloss": "gamma" },
            { "lemma": "delta", "gloss": "delta" },
            { "lemma": "epsilon", "gloss": "epsilon" }
          ],
          "recycle": [],
          "teacher": {
            "scene": "s",
            "doNot": [],
            "pronunciation": [ { "word": "alfa", "respelling": "AL-fa" } ],
            "errorNote": "e"
          },
          "warmUp": [ { "pl": "Warm." } ],
          "story": { "sentences": [
            { "pl": "Alfa jest tutaj." },
            { "pl": "Beta jest tam." },
            { "pl": "Gamma jest dobra." },
            { "pl": "Delta jest nowa." },
            { "pl": "Epsilon jest mala." }
          ] },
          "circle": [
            { "pl": "Czy alfa?", "answer": true },
            { "pl": "Czy beta?", "answer": false },
            { "pl": "Czy gamma?", "answer": true }
          ],
          "talk": [
            { "speaker": "Mąż", "pl": "Alfa." },
            { "speaker": "Żona", "pl": "Beta." },
            { "speaker": "Mąż", "pl": "Gamma." },
            { "speaker": "Żona", "pl": "Delta." }
          ],
          "grammar": {
            "meaning": "m",
            "form": [ "f1" ],
            "enToPl": "x",
            "examples": [
              { "pl": "Alfa.", "gloss": "Alpha." },
              { "pl": "Beta.", "gloss": "Beta." },
              { "pl": "Gamma.", "gloss": "Gamma." }
            ]
          },
          "practice": [
            { "type": "gap", "prompt": "p1", "answer": "a1", "open": false },
            { "type": "gap", "prompt": "p2", "answer": "a2", "open": false },
            { "type": "gap", "prompt": "p3", "answer": "a3", "open": false },
            { "type": "gap", "prompt": "p4", "answer": "a4", "open": false },
            { "type": "gap", "prompt": "p5", "answer": "a5", "open": false },
            { "type": "gap", "prompt": "p6", "answer": "a6", "open": false }
          ],
          "speak": [
            { "text": "s1" },
            { "text": "s2" },
            { "text": "s3" },
            { "text": "s4" }
          ],
          "close": { "ruleEn": "r", "homework": "h" }
        }
    """.trimIndent()
}
