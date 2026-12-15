package com.snapspend.core.items

val DEFAULT_CATEGORIES: List<String> =
    listOf(
        "Dairy & Eggs",
        "Bakery",
        "Fruit & Veg",
        "Meat & Fish",
        "Pantry",
        "Snacks & Sweets",
        "Drinks & Coffee",
        "Frozen",
        "Household & Cleaning",
        "Personal care",
        "Eating out",
        "Phone & Top-ups",
        "Transport & Passes",
        "Clothes & Shoes",
        "Electronics",
        "Hardware & Tools",
        "Rent & Bills",
        "Subscriptions & Online",
        "Health & Pharmacy",
        "Education & Fees",
        "Other",
    )

val NON_SHOP_CATEGORIES: List<String> =
    listOf(
        "Transport & Passes",
        "Clothes & Shoes",
        "Electronics",
        "Hardware & Tools",
        "Rent & Bills",
        "Subscriptions & Online",
        "Health & Pharmacy",
        "Education & Fees",
    )

const val PASS_CATEGORY = "Transport & Passes"

const val FALLBACK_CATEGORY = "Other"

const val MAX_CATEGORY_LENGTH = 40

private val SPACES = Regex("[\\s\\p{Zs}]+")

fun coerceCategory(
    category: String,
    categories: List<String> = DEFAULT_CATEGORIES,
): String {
    val wanted = category.trim().lowercase()
    val match = categories.firstOrNull { it.lowercase() == wanted }
    if (match != null) return match
    if (categories.contains(FALLBACK_CATEGORY)) return FALLBACK_CATEGORY
    return categories.lastOrNull() ?: FALLBACK_CATEGORY
}

fun cleanName(value: String): String = value.trim().replace(SPACES, " ")

fun checkCategoryName(
    name: String,
    existing: List<String>,
    current: String? = null,
): String? {
    val cleaned = cleanName(name)
    if (cleaned.isEmpty()) return "Enter a name"
    if (cleaned.length > MAX_CATEGORY_LENGTH) return "At most $MAX_CATEGORY_LENGTH characters"
    val key = cleaned.lowercase()
    val clash = existing.firstOrNull { it.lowercase() == key && it != current }
    return if (clash != null) "\"$clash\" already exists" else null
}
