package com.kimi.englishlessonapp.backup

import com.kimi.englishlessonapp.data.local.content.CardEntity

/**
 * Exports derived cards as an Anki-importable TSV (SPEC "Backup & portability").
 *
 * Header: `#separator:tab`, `#html:false`, `#tags column:3`, `#guid column:4`. Rows are
 * `front<TAB>back<TAB>tags<TAB>guid`, where the guid is the stable `cardKey` (so Anki dedupes on
 * card identity, not on front text). Output is a plain `String`; callers must write it as **UTF-8
 * without BOM**. Tabs/newlines inside a field are replaced with a space because Anki's TSV format
 * cannot represent them.
 */
object TsvExporter {
    val HEADER_LINES = listOf(
        "#separator:tab",
        "#html:false",
        "#tags column:3",
        "#guid column:4",
    )

    data class Row(val front: String, val back: String, val tags: String, val guid: String)

    fun export(rows: List<Row>): String = buildString {
        HEADER_LINES.forEach { line -> append(line).append('\n') }
        rows.forEach { row ->
            append(escape(row.front)).append('\t')
                .append(escape(row.back)).append('\t')
                .append(escape(row.tags)).append('\t')
                .append(escape(row.guid)).append('\n')
        }
    }

    fun exportCards(cards: List<CardEntity>): String = export(cards.map(::rowFor))

    fun rowFor(card: CardEntity): Row = Row(
        front = card.prompt,
        back = card.answer,
        tags = "polish ${card.packId} ${card.lessonKey} ${card.type.key}",
        guid = card.cardKey,
    )

    fun escape(field: String): String = field
        .replace('\t', ' ')
        .replace('\r', ' ')
        .replace('\n', ' ')

    /** UTF-8 bytes with no byte-order mark. */
    fun exportBytes(rows: List<Row>): ByteArray = export(rows).toByteArray(Charsets.UTF_8)
}
