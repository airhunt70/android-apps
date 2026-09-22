package com.kimi.reminderapp

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node

class LocalizationResourcesTest {
    private data class ResourceSet(
        val strings: Set<String>,
        val nonTranslatable: Set<String>,
        val stringTexts: Map<String, List<String>>,
        val pluralQuantities: Map<String, Set<String>>,
        val pluralTexts: Map<String, Map<String, List<String>>>,
    )

    private val polishPluralCategories = setOf("one", "few", "many", "other")

    @Test
    fun polishTranslatesEveryTranslatableStringWithNoExtras() {
        val en = parse(defaultStrings())
        val pl = parse(polishStrings())
        val required = en.strings - en.nonTranslatable

        assertEquals("missing Polish translations", required - pl.strings, emptySet<String>())
        assertEquals("Polish keys absent from the default resources", pl.strings - required, emptySet<String>())
    }

    @Test
    fun polishDefinesEveryPluralWithAllPolishCategories() {
        val en = parse(defaultStrings())
        val pl = parse(polishStrings())

        assertEquals(en.pluralQuantities.keys, pl.pluralQuantities.keys)
        pl.pluralQuantities.forEach { (name, quantities) ->
            assertEquals("plural '$name' categories", polishPluralCategories, quantities)
        }
    }

    @Test
    fun formatSpecifiersMatchBetweenEnglishAndPolish() {
        val en = parse(defaultStrings())
        val pl = parse(polishStrings())

        (en.strings - en.nonTranslatable).forEach { name ->
            assertEquals("format specifiers for '$name'", en.stringTexts[name], pl.stringTexts[name])
        }
        en.pluralQuantities.keys.forEach { name ->
            val enItems = en.pluralTexts.getValue(name)
            val plItems = pl.pluralTexts.getValue(name)
            enItems.forEach { (quantity, text) ->
                val translated = plItems[quantity]
                assertTrue("missing '$quantity' for plural '$name'", translated != null)
                assertEquals("format specifiers for plural '$name' ($quantity)", text, translated)
            }
        }
    }

    private fun parse(file: File): ResourceSet {
        val document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(file)
        val strings = mutableSetOf<String>()
        val nonTranslatable = mutableSetOf<String>()
        val stringTexts = mutableMapOf<String, List<String>>()
        val pluralQuantities = mutableMapOf<String, Set<String>>()
        val pluralTexts = mutableMapOf<String, Map<String, List<String>>>()
        val children = document.documentElement.childNodes
        for (index in 0 until children.length) {
            val node = children.item(index)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            when (node.nodeName) {
                "string" -> {
                    val element = node as Element
                    val name = element.getAttribute("name")
                    strings += name
                    stringTexts[name] = formatSpecifiers(element.textContent)
                    if (element.getAttribute("translatable") == "false") nonTranslatable += name
                }
                "plurals" -> {
                    val element = node as Element
                    val name = element.getAttribute("name")
                    val items = element.getElementsByTagName("item")
                    val quantities = mutableSetOf<String>()
                    val texts = mutableMapOf<String, List<String>>()
                    for (itemIndex in 0 until items.length) {
                        val item = items.item(itemIndex) as Element
                        val quantity = item.getAttribute("quantity")
                        quantities += quantity
                        texts[quantity] = formatSpecifiers(item.textContent)
                    }
                    pluralQuantities[name] = quantities
                    pluralTexts[name] = texts
                }
            }
        }
        return ResourceSet(strings, nonTranslatable, stringTexts, pluralQuantities, pluralTexts)
    }

    private fun formatSpecifiers(text: String): List<String> =
        Regex("""%\d+\$[a-zA-Z]""").findAll(text).map { it.value }.toList()

    private fun defaultStrings(): File = findResource("src/main/res/values/strings.xml")

    private fun polishStrings(): File = findResource("src/main/res/values-pl/strings.xml")

    private fun findResource(relativePath: String): File {
        val roots = generateSequence(File("").absoluteFile) { it.parentFile }
        for (root in roots) {
            val direct = File(root, relativePath)
            if (direct.isFile) return direct
            val underApp = File(root, "app/$relativePath")
            if (underApp.isFile) return underApp
        }
        error("could not locate $relativePath from ${File("").absolutePath}")
    }
}
