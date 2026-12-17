package com.snapspend.core.money

/**
 * Virtual card numbers that shops print for a phone payment, with the real card behind each (D121).
 * Google Wallet makes a new one when the card is added on another phone.
 */
private val VIRTUAL_CARDS = mapOf("3588" to "8061")

/** Last 4 digits of the real card; any other number is returned as it is. */
fun realCard(last4: String?): String? = VIRTUAL_CARDS[last4] ?: last4
