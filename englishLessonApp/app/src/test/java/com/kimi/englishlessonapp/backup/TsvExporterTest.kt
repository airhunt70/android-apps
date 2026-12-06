package com.kimi.englishlessonapp.backup

import com.kimi.englishlessonapp.content.CardType
import com.kimi.englishlessonapp.data.local.content.CardEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TsvExporterTest {

    @Test
    fun headerHasTheRequiredAnkiDirectivesInOrder() {
        val lines = TsvExporter.export(emptyList()).trimEnd('\n').lines()

        assertEquals(
            listOf("#separator:tab", "#html:false", "#tags column:3", "#guid column:4"),
            lines,
        )
    }

    @Test
    fun rowsAreFrontBackTagsGuidTabSeparated() {
        val output = TsvExporter.export(
            listOf(TsvExporter.Row("kot", "cat", "polish addon lsn1 recognition", "addon/lsn1/recognition/abc")),
        )

        val row = output.trimEnd('\n').lines().last()
        assertEquals(
            listOf("kot", "cat", "polish addon lsn1 recognition", "addon/lsn1/recognition/abc"),
            row.split('\t'),
        )
    }

    @Test
    fun outputIsUtf8WithoutBom() {
        val bytes = TsvExporter.exportBytes(listOf(TsvExporter.Row("żaba", "frog", "polish", "g")))

        assertFalse(bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte())
        assertEquals('#', bytes[0].toInt().toChar())
        assertTrue(bytes.toString(Charsets.UTF_8).contains("żaba"))
    }

    @Test
    fun escapesTabsAndNewlinesInFields() {
        val output = TsvExporter.export(
            listOf(TsvExporter.Row("a\tb", "c\nd\re", "t", "g")),
        )

        val row = output.trimEnd('\n').lines().last()
        assertEquals(listOf("a b", "c d e", "t", "g"), row.split('\t'))
    }

    @Test
    fun mapsDerivedCardsToRows() {
        val card = CardEntity(
            cardKey = "addon/lsn1/recognition/abc",
            packId = "addon",
            lessonKey = "lsn1",
            type = CardType.RECOGNITION,
            prompt = "kot",
            answer = "cat",
            audioText = "kot",
            sourceId = "abc",
            ordinal = 0,
        )

        assertEquals(
            TsvExporter.Row(
                front = "kot",
                back = "cat",
                tags = "polish addon lsn1 recognition",
                guid = "addon/lsn1/recognition/abc",
            ),
            TsvExporter.rowFor(card),
        )
        assertTrue(
            TsvExporter.exportCards(listOf(card))
                .contains("kot\tcat\tpolish addon lsn1 recognition\taddon/lsn1/recognition/abc"),
        )
    }
}
