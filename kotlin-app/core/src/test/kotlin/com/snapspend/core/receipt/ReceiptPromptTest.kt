package com.snapspend.core.receipt

import com.snapspend.core.items.DEFAULT_CATEGORIES
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReceiptPromptTest {
    private val spec: String =
        File(System.getProperty("repoRoot"), "docs/SPEC.md").readText()

    private val section5: String =
        spec.substring(
            spec.indexOf("## 5. Gemini contract"),
            spec.indexOf("## 6."),
        )

    private val fences: List<String> =
        Regex("```[a-z]*\\n([\\s\\S]*?)\\n```")
            .findAll(section5)
            .map { it.groupValues[1] }
            .toList()

    @Test
    fun hasPromptAndResponseSchemaBlocks() {
        assertEquals(2, fences.size)
    }

    @Test
    fun promptTemplateMatchesSpec() {
        assertEquals(fences[0], RECEIPT_PROMPT_TEMPLATE)
    }

    @Test
    fun responseSchemaMatchesSpec() {
        assertEquals(
            Json.parseToJsonElement(fences[1]),
            RECEIPT_RESPONSE_SCHEMA,
        )
    }

    @Test
    fun fillsCategoryList() {
        val prompt = buildReceiptPrompt(listOf("Dairy & Eggs", "Bakery", "Other"))
        assertTrue(prompt.contains("Categories: Dairy & Eggs, Bakery, Other"))
        assertFalse(prompt.contains("{CATEGORY_LIST}"))
    }

    @Test
    fun usesDefaultCategories() {
        assertTrue(buildReceiptPrompt().contains("Categories: ${DEFAULT_CATEGORIES.joinToString(", ")}"))
    }
}
