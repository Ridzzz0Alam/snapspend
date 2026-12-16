package com.snapspend.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.items.DEFAULT_CATEGORIES
import com.snapspend.core.receipt.StoreAlias

data class LiveLists(
    val categories: List<String>,
    val aliases: List<StoreAlias>,
    val loaded: Boolean,
)

@Composable
fun rememberLiveLists(db: SnapSpendDatabase): LiveLists {
    val categories by db.categoryDao().namesFlow().collectAsStateWithLifecycle(initialValue = null)
    val aliases by db.storeAliasDao().allOrderedFlow().collectAsStateWithLifecycle(initialValue = null)
    val categoryList = categories?.takeIf { it.isNotEmpty() } ?: DEFAULT_CATEGORIES
    val aliasList = aliases?.map { StoreAlias(it.raw, it.canonical) } ?: emptyList()
    return LiveLists(
        categories = categoryList,
        aliases = aliasList,
        loaded = categories != null && aliases != null,
    )
}
