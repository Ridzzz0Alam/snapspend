package com.snapspend.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class HomeOpen(
    val savedId: String? = null,
    val date: String? = null,
    val day: String? = null,
)

/**
 * A one-shot request for Home: open a saved expense with its highlight (D89) or open a day (D98).
 * Consumed by Home when it handles it, so going back to Home later doesn't replay the animation.
 */
class HomeLaunchState {
    private val _open = MutableStateFlow<HomeOpen?>(null)
    val open: StateFlow<HomeOpen?> = _open

    fun openSaved(
        id: String,
        date: String,
    ) {
        _open.value = HomeOpen(savedId = id, date = date)
    }

    fun openDay(day: String) {
        _open.value = HomeOpen(day = day)
    }

    fun consume() {
        _open.value = null
    }
}
