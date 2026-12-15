package com.snapspend.core.items

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoriesTest {
    @Test
    fun defaultsInOrder() {
        assertEquals(21, DEFAULT_CATEGORIES.size)
        assertEquals("Dairy & Eggs", DEFAULT_CATEGORIES.first())
        assertEquals("Other", DEFAULT_CATEGORIES.last())
        assertEquals(8, NON_SHOP_CATEGORIES.size)
        assertTrue(DEFAULT_CATEGORIES.containsAll(NON_SHOP_CATEGORIES))
        assertTrue(NON_SHOP_CATEGORIES.contains(PASS_CATEGORY))
    }

    @Test
    fun cleanNameCollapsesWhitespace() {
        assertEquals("Dairy & Eggs", cleanName("  Dairy   &  Eggs "))
    }

    @Test
    fun checkCategoryNameAcceptsNewAndReCasedCurrent() {
        val list = listOf("Bakery", "Other")
        assertNull(checkCategoryName("Pets", list))
        assertNull(checkCategoryName("BAKERY", list, "Bakery"))
    }

    @Test
    fun checkCategoryNameRejectsEmptyLongAndDuplicates() {
        val list = listOf("Bakery", "Other")
        assertTrue(checkCategoryName("   ", list)!!.contains("Enter"))
        assertTrue(checkCategoryName("x".repeat(41), list)!!.contains("40"))
        assertTrue(checkCategoryName(" bakery ", list)!!.contains("already exists"))
        assertTrue(checkCategoryName("other", list, "Bakery")!!.contains("already exists"))
    }
}
